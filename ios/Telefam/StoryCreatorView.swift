import SwiftUI
import PhotosUI
import AVFoundation

struct StoryCreatorView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient
    @ObservedObject var store: StoriesStore
    let onClose: () -> Void

    @State private var mode: StoryMode = .photos
    @State private var photoSlides: [StoryDraftSlide] = []
    @State private var activePhotoIndex = 0
    @State private var videoSlide: StoryDraftSlide?
    @State private var textSlide = StoryDraftSlide(mode: .text)

    @State private var visibility: StoryVisibility = .public
    @State private var customAudienceIds: Set<String> = []
    @State private var selectedMusic: StoryMusicTrackDTO?
    @State private var locationLabel = ""
    @State private var aiLabeled = false
    @State private var linkUrl = ""
    @State private var linkLabel = ""
    @State private var expiresHours = 24

    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var selectedVideoItem: PhotosPickerItem?

    @State private var showTextSheet = false
    @State private var showStickerSheet = false
    @State private var showMusicSheet = false
    @State private var showPrivacySheet = false
    @State private var showLocationSheet = false
    @State private var showSettingsSheet = false
    @State private var showCamera = false
    @State private var showVideoPicker = false
    @State private var alertMessage: String?

    private var bg: Color { scheme == .dark ? Color(red: 0.02, green: 0.02, blue: 0.03) : .white }
    private var pillSurface: Color { scheme == .dark ? Color(red: 0.08, green: 0.08, blue: 0.10) : Color(red: 0.95, green: 0.96, blue: 0.97) }

    private var canShare: Bool {
        switch mode {
        case .photos: return !photoSlides.isEmpty
        case .videos: return videoSlide != nil
        case .text: return !textSlide.textBody.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !textSlide.overlays.isEmpty
        case .camera: return false
        }
    }

    var body: some View {
        ZStack {
            bg.ignoresSafeArea()
            VStack(spacing: 0) {
                // Header matching reference image 1
                HStack {
                    Button(action: onClose) {
                        Image(systemName: "xmark")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundColor(.primary)
                            .frame(width: 48, height: 48)
                    }
                    Spacer()
                    Text("Create Story")
                        .font(.inter(19, weight: .bold))
                        .foregroundColor(.primary)
                    Spacer()
                    Button { showSettingsSheet = true } label: {
                        Image(systemName: "gearshape")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundColor(.primary)
                            .frame(width: 48, height: 48)
                    }
                }
                .padding(.horizontal, 8)

                ScrollView {
                    VStack(spacing: 12) {
                        // 4 rounded mode pills
                        HStack(spacing: 8) {
                            modePill("Photos", systemIcon: "photo", active: mode == .photos) { mode = .photos }
                            modePill("Videos", systemIcon: "play.rectangle", active: mode == .videos) { mode = .videos }
                            modePill("Text", textGlyph: "Aa", active: mode == .text) { mode = .text }
                            modePill("Camera", systemIcon: "camera", active: false) { showCamera = true }
                        }

                        if mode == .videos {
                            if videoSlide != nil {
                                StoryVideoTrimmerView(
                                    slide: Binding(
                                        get: { videoSlide ?? StoryDraftSlide(mode: .videos) },
                                        set: { videoSlide = $0 }
                                    ),
                                    onPickAnother: { showVideoPicker = true },
                                    onRemove: { videoSlide = nil },
                                    onAddText: { showTextSheet = true },
                                    onAddSticker: { showStickerSheet = true }
                                )
                            } else {
                                PhotosPicker(selection: $selectedVideoItem, matching: .videos) {
                                    emptyCard(icon: "video", title: "Select video")
                                }
                            }
                        } else if mode == .text {
                            let bgSpec = StoryCatalog.background(for: textSlide.textBgId)
                            VStack(spacing: 10) {
                                ZStack {
                                    LinearGradient(colors: [bgSpec.start, bgSpec.end], startPoint: .topLeading, endPoint: .bottomTrailing)
                                    TextField("Type...", text: $textSlide.textBody, axis: .vertical)
                                        .font(.system(size: 26, weight: .bold, design: StoryCatalog.fontDesign(for: textSlide.textFontId)))
                                        .foregroundColor(StoryCatalog.color(fromHex: textSlide.textColorHex))
                                        .multilineTextAlignment(.center)
                                        .padding(24)
                                    overlaysLayer(overlays: $textSlide.overlays)
                                    VStack {
                                        HStack {
                                            Spacer()
                                            floatingTool("face.smiling") { showStickerSheet = true }
                                                .padding(12)
                                        }
                                        Spacer()
                                    }
                                }
                                .frame(height: 360)
                                .clipShape(RoundedRectangle(cornerRadius: 20))

                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 8) {
                                        ForEach(StoryCatalog.textBackgrounds) { swatch in
                                            Circle()
                                                .fill(LinearGradient(colors: [swatch.start, swatch.end], startPoint: .topLeading, endPoint: .bottomTrailing))
                                                .frame(width: 34, height: 34)
                                                .overlay(Circle().stroke(textSlide.textBgId == swatch.id ? Color.white : Color.clear, lineWidth: 3))
                                                .onTapGesture { textSlide.textBgId = swatch.id }
                                        }
                                    }
                                }

                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 8) {
                                        ForEach(StoryCatalog.fonts, id: \.id) { f in
                                            Text(f.label)
                                                .font(.system(size: 13, weight: .semibold, design: StoryCatalog.fontDesign(for: f.id)))
                                                .foregroundColor(textSlide.textFontId == f.id ? .white : .primary)
                                                .padding(.horizontal, 14)
                                                .padding(.vertical, 10)
                                                .background(textSlide.textFontId == f.id ? Color.telefamRed : pillSurface)
                                                .clipShape(Capsule())
                                                .onTapGesture { textSlide.textFontId = f.id }
                                        }
                                    }
                                }

                                ScrollView(.horizontal, showsIndicators: false) {
                                    HStack(spacing: 6) {
                                        ForEach(StoryCatalog.textColors, id: \.self) { hex in
                                            Circle()
                                                .fill(StoryCatalog.color(fromHex: hex))
                                                .frame(width: 28, height: 28)
                                                .overlay(Circle().stroke(textSlide.textColorHex == hex ? Color.telefamRed : Color.gray.opacity(0.35), lineWidth: textSlide.textColorHex == hex ? 3 : 1))
                                                .onTapGesture { textSlide.textColorHex = hex }
                                        }
                                    }
                                }
                            }
                        } else {
                            if let active = photoSlides[safe: activePhotoIndex], let img = active.image {
                                ZStack {
                                    Image(uiImage: img)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(height: 380)
                                        .clipped()
                                    overlaysLayer(overlays: Binding(
                                        get: { photoSlides[safe: activePhotoIndex]?.overlays ?? [] },
                                        set: { if photoSlides.indices.contains(activePhotoIndex) { photoSlides[activePhotoIndex].overlays = $0 } }
                                    ))
                                    VStack {
                                        HStack {
                                            Spacer()
                                            HStack(spacing: 8) {
                                                floatingTool("face.smiling") { showStickerSheet = true }
                                                Button { showTextSheet = true } label: {
                                                    HStack(spacing: 5) {
                                                        Image(systemName: "sparkles").font(.system(size: 14, weight: .semibold))
                                                        Text("Aa").font(.inter(14, weight: .bold))
                                                    }
                                                    .foregroundColor(.white)
                                                    .padding(.horizontal, 14)
                                                    .frame(height: 40)
                                                    .background(Color.black.opacity(0.62))
                                                    .clipShape(Capsule())
                                                }
                                            }
                                            .padding(12)
                                        }
                                        Spacer()
                                    }
                                }
                                .frame(height: 380)
                                .clipShape(RoundedRectangle(cornerRadius: 20))
                            } else {
                                PhotosPicker(selection: $selectedPhotoItems, maxSelectionCount: StoryCatalog.maxPhotos, matching: .images) {
                                    emptyCard(icon: "photo.badge.plus", title: "Add photos")
                                }
                            }

                            // Horizontal thumbnail rail up to 10
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 8) {
                                    ForEach(Array(photoSlides.enumerated()), id: \.element.id) { idx, slide in
                                        ZStack(alignment: .topTrailing) {
                                            if let img = slide.image {
                                                Image(uiImage: img)
                                                    .resizable()
                                                    .scaledToFill()
                                                    .frame(width: 66, height: 66)
                                                    .clipped()
                                            }
                                            if idx == activePhotoIndex {
                                                Button {
                                                    photoSlides.remove(at: idx)
                                                    activePhotoIndex = max(0, min(activePhotoIndex, photoSlides.count - 1))
                                                } label: {
                                                    Image(systemName: "xmark")
                                                        .font(.system(size: 10, weight: .bold))
                                                        .foregroundColor(.white)
                                                        .frame(width: 20, height: 20)
                                                        .background(Color.black.opacity(0.75))
                                                        .clipShape(Circle())
                                                        .padding(3)
                                                }
                                            }
                                        }
                                        .clipShape(RoundedRectangle(cornerRadius: 14))
                                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(idx == activePhotoIndex ? Color.telefamRed : Color.clear, lineWidth: 2.5))
                                        .onTapGesture { activePhotoIndex = idx }
                                    }

                                    if photoSlides.count < StoryCatalog.maxPhotos {
                                        PhotosPicker(selection: $selectedPhotoItems, maxSelectionCount: max(1, StoryCatalog.maxPhotos - photoSlides.count), matching: .images) {
                                            RoundedRectangle(cornerRadius: 14)
                                                .fill(pillSurface)
                                                .frame(width: 66, height: 66)
                                                .overlay(Image(systemName: "plus").font(.system(size: 22, weight: .semibold)).foregroundColor(.primary))
                                        }
                                    }
                                }
                            }
                        }

                        // Pill rows matching reference image 1
                        optionRow(icon: "music.note", title: selectedMusic.map { "\($0.title) • \($0.artist)" } ?? "Add Music", subtitle: nil) {
                            showMusicSheet = true
                        }
                        optionRow(icon: "person.2.fill", title: "Share to", subtitle: "Your story • \(visibility.label)") {
                            showPrivacySheet = true
                        }
                        optionRow(icon: "mappin.and.ellipse", title: locationLabel.isEmpty ? "Add location" : locationLabel, subtitle: nil) {
                            showLocationSheet = true
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
                }

                // Full-width crimson Share Story CTA
                Button {
                    let slides: [StoryDraftSlide]
                    switch mode {
                    case .photos: slides = photoSlides
                    case .videos: slides = videoSlide.map { [$0] } ?? []
                    case .text: slides = [textSlide]
                    case .camera: slides = []
                    }
                    guard !slides.isEmpty else { return }
                    store.uploadStory(
                        authClient: authClient,
                        slides: slides,
                        visibility: visibility,
                        expiresHours: expiresHours,
                        aiLabeled: aiLabeled,
                        locationLabel: locationLabel.isEmpty ? nil : locationLabel,
                        linkUrl: linkUrl.isEmpty ? nil : linkUrl,
                        linkLabel: linkLabel.isEmpty ? nil : linkLabel,
                        musicTrack: selectedMusic,
                        customAudienceIds: Array(customAudienceIds)
                    )
                    onClose()
                } label: {
                    Text("Share Story")
                        .font(.inter(16, weight: .bold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity, minHeight: 54)
                        .background(canShare ? Color.telefamRed : Color.telefamRed.opacity(0.4))
                        .clipShape(Capsule())
                }
                .disabled(!canShare)
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }
        }
        .onAppear {
            Task { await store.refreshMutualFriends(authClient: authClient) }
        }
        .photosPicker(isPresented: $showVideoPicker, selection: $selectedVideoItem, matching: .videos)
        .onChange(of: selectedPhotoItems) { items in
            guard !items.isEmpty else { return }
            Task {
                for item in items {
                    guard photoSlides.count < StoryCatalog.maxPhotos,
                          let data = try? await item.loadTransferable(type: Data.self),
                          let img = UIImage(data: data) else { continue }
                    let slide = StoryDraftSlide(
                        mode: .photos,
                        image: img,
                        mimeType: "image/jpeg",
                        fileSizeBytes: Int64(data.count),
                        naturalWidth: Int(img.size.width),
                        naturalHeight: Int(img.size.height)
                    )
                    photoSlides.append(slide)
                    activePhotoIndex = photoSlides.count - 1
                }
                selectedPhotoItems = []
            }
        }
        .onChange(of: selectedVideoItem) { item in
            guard let item else { return }
            Task {
                if let url = try? await item.loadTransferable(type: StoryVideoTransferable.self)?.url {
                    let asset = AVAsset(url: url)
                    let durMs = Int64(CMTimeGetSeconds(try asset.load(.duration)) * 1000)
                    let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int64) ?? 0
                    if size > StoryCatalog.maxVideoBytes {
                        alertMessage = "Max 50 MB video"
                        return
                    }
                    videoSlide = StoryDraftSlide(
                        mode: .videos,
                        videoURL: url,
                        mimeType: "video/mp4",
                        fileSizeBytes: size,
                        durationMs: max(durMs, 1000),
                        trimStartMs: 0,
                        trimEndMs: min(max(durMs, 1000), Int64(StoryCatalog.maxVideoDurationSec * 1000))
                    )
                    mode = .videos
                }
                selectedVideoItem = nil
            }
        }
        .fullScreenCover(isPresented: $showCamera) {
            StoryCameraCaptureView(
                onPhotoCaptured: { img in
                    if photoSlides.count < StoryCatalog.maxPhotos {
                        photoSlides.append(StoryDraftSlide(mode: .photos, image: img, naturalWidth: Int(img.size.width), naturalHeight: Int(img.size.height)))
                        activePhotoIndex = photoSlides.count - 1
                    }
                    mode = .photos
                    showCamera = false
                },
                onVideoCaptured: { url, durMs, w, h in
                    videoSlide = StoryDraftSlide(mode: .videos, videoURL: url, mimeType: "video/mp4", naturalWidth: w, naturalHeight: h, durationMs: durMs, trimStartMs: 0, trimEndMs: min(durMs, 120_000))
                    mode = .videos
                    showCamera = false
                },
                onClose: { showCamera = false }
            )
        }
        .sheet(isPresented: $showTextSheet) {
            StoryCoverTextSheet { txt, fontId, colorHex, bgHex in
                let overlay = StoryOverlayDTO(id: UUID().uuidString, type: "TEXT", text: txt, fontId: fontId, textColorHex: colorHex, bgColorHex: bgHex)
                appendOverlay(overlay)
                showTextSheet = false
            }
        }
        .sheet(isPresented: $showStickerSheet) {
            StoryStickerSheet { url in
                appendOverlay(StoryOverlayDTO(id: UUID().uuidString, type: "STICKER", stickerUrl: url))
                showStickerSheet = false
            }
        }
        .sheet(isPresented: $showMusicSheet) {
            StoryMusicSheet(authClient: authClient, store: store, selected: selectedMusic) { track in
                selectedMusic = track
                showMusicSheet = false
            }
        }
        .sheet(isPresented: $showPrivacySheet) {
            StoryPrivacyPickerSheet(visibility: visibility, selectedIds: customAudienceIds, friends: store.mutualFriends) { vis, ids in
                visibility = vis
                customAudienceIds = ids
                showPrivacySheet = false
            }
        }
        .sheet(isPresented: $showLocationSheet) {
            NavigationStack {
                Form {
                    TextField("City or place", text: $locationLabel)
                }
                .navigationTitle("Add location")
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { showLocationSheet = false }
                    }
                }
            }
        }
        .sheet(isPresented: $showSettingsSheet) {
            NavigationStack {
                Form {
                    Toggle("AI content", isOn: $aiLabeled)
                    Section("Link") {
                        TextField("https://example.com", text: $linkUrl)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.URL)
                        TextField("Button label", text: $linkLabel)
                    }
                    Section("Expires in") {
                        Picker("Duration", selection: $expiresHours) {
                            ForEach(StoryCatalog.expirationOptions, id: \.self) { h in
                                Text("\(h)h").tag(h)
                            }
                        }
                        .pickerStyle(.segmented)
                    }
                }
                .navigationTitle("Story Settings")
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { showSettingsSheet = false }
                    }
                }
            }
        }
        .alert("Story", isPresented: Binding(get: { alertMessage != nil }, set: { if !$0 { alertMessage = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(alertMessage ?? "")
        }
    }

    private func appendOverlay(_ overlay: StoryOverlayDTO) {
        switch mode {
        case .photos:
            if photoSlides.indices.contains(activePhotoIndex) { photoSlides[activePhotoIndex].overlays.append(overlay) }
        case .videos:
            videoSlide?.overlays.append(overlay)
        case .text:
            textSlide.overlays.append(overlay)
        case .camera:
            break
        }
    }

    @ViewBuilder
    private func overlaysLayer(overlays: Binding<[StoryOverlayDTO]>) -> some View {
        GeometryReader { geo in
            ForEach(overlays) { $overlay in
                ZStack(alignment: .topTrailing) {
                    if overlay.type == "STICKER", let url = overlay.stickerUrl.flatMap(URL.init(string:)) {
                        AsyncImage(url: url) { phase in
                            if let img = phase.image { img.resizable().scaledToFit() }
                        }
                        .frame(width: 112, height: 112)
                    } else if overlay.type == "TEXT", let txt = overlay.text {
                        Text(txt)
                            .font(.system(size: 22, weight: .bold, design: StoryCatalog.fontDesign(for: overlay.fontId)))
                            .foregroundColor(StoryCatalog.color(fromHex: overlay.textColorHex))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(overlay.bgColorHex.map { StoryCatalog.color(fromHex: $0) } ?? Color.clear)
                            .clipShape(RoundedRectangle(cornerRadius: 10))
                    }
                    Button {
                        overlays.wrappedValue.removeAll(where: { $0.id == overlay.id })
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 22, height: 22)
                            .background(Color.black.opacity(0.75))
                            .clipShape(Circle())
                    }
                    .offset(x: 8, y: -8)
                }
                .scaleEffect(CGFloat(min(max(overlay.scale, Double(StoryCatalog.minOverlayScale)), Double(StoryCatalog.maxOverlayScale))))
                .position(x: geo.size.width * overlay.x, y: geo.size.height * overlay.y)
                .gesture(DragGesture().onChanged { g in
                    overlay.x = min(max(Double(g.location.x / max(geo.size.width, 1)), 0.08), 0.92)
                    overlay.y = min(max(Double(g.location.y / max(geo.size.height, 1)), 0.08), 0.92)
                })
                .gesture(MagnificationGesture().onChanged { val in
                    overlay.scale = min(max(Double(val), Double(StoryCatalog.minOverlayScale)), Double(StoryCatalog.maxOverlayScale))
                })
            }
        }
    }

    private func modePill(_ title: String, systemIcon: String? = nil, textGlyph: String? = nil, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                if let textGlyph {
                    Text(textGlyph).font(.inter(20, weight: .bold)).foregroundColor(.primary)
                } else if let systemIcon {
                    Image(systemName: systemIcon).font(.system(size: 20, weight: .medium)).foregroundColor(.primary)
                }
                Text(title).font(.inter(12, weight: .semibold)).foregroundColor(.primary)
            }
            .frame(maxWidth: .infinity, minHeight: 72)
            .background(pillSurface)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(active ? Color.telefamRed : Color.clear, lineWidth: 1.8))
        }
    }

    private func floatingTool(_ icon: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(.white)
                .frame(width: 40, height: 40)
                .background(Color.black.opacity(0.62))
                .clipShape(Circle())
        }
    }

    private func emptyCard(icon: String, title: String) -> some View {
        VStack(spacing: 10) {
            Image(systemName: icon).font(.system(size: 40, weight: .medium)).foregroundColor(.telefamRed)
            Text(title).font(.inter(16, weight: .semibold)).foregroundColor(.primary)
        }
        .frame(maxWidth: .infinity, minHeight: 320)
        .background(pillSurface)
        .clipShape(RoundedRectangle(cornerRadius: 20))
    }

    private func optionRow(icon: String, title: String, subtitle: String?, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundColor(.primary).frame(width: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.inter(15, weight: .semibold)).foregroundColor(.primary).lineLimit(1)
                    if let subtitle {
                        Text(subtitle).font(.inter(12, weight: .regular)).foregroundColor(.secondary).lineLimit(1)
                    }
                }
                Spacer()
                Image(systemName: "chevron.right").font(.system(size: 14, weight: .semibold)).foregroundColor(.secondary)
            }
            .padding(.horizontal, 16)
            .frame(maxWidth: .infinity, minHeight: subtitle == nil ? 56 : 62)
            .background(pillSurface)
            .clipShape(RoundedRectangle(cornerRadius: 18))
        }
    }
}

private struct StoryVideoTransferable: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .movie) { movie in
            SentTransferredFile(movie.url)
        } importing: { received in
            let copy = FileManager.default.temporaryDirectory.appendingPathComponent("story_pick_\(UUID().uuidString).mp4")
            if FileManager.default.fileExists(atPath: copy.path) { try? FileManager.default.removeItem(at: copy) }
            try FileManager.default.copyItem(at: received.file, to: copy)
            return Self(url: copy)
        }
    }
}

private struct StoryCoverTextSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var fontId = "inter"
    @State private var colorHex = "#FFFFFF"
    @State private var bgHex: String? = nil
    let onApply: (String, String, String, String?) -> Void

    var body: some View {
        NavigationStack {
            Form {
                TextField("Type", text: $text, axis: .vertical)
                Section("Font") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(StoryCatalog.fonts, id: \.id) { f in
                                Button(f.label) { fontId = f.id }
                                    .padding(.horizontal, 12).padding(.vertical, 6)
                                    .background(fontId == f.id ? Color.telefamRed : Color.secondary.opacity(0.15))
                                    .foregroundColor(fontId == f.id ? .white : .primary)
                                    .clipShape(Capsule())
                            }
                        }
                    }
                }
                Section("Color") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            ForEach(StoryCatalog.textColors, id: \.self) { hex in
                                Circle().fill(StoryCatalog.color(fromHex: hex)).frame(width: 28, height: 28)
                                    .overlay(Circle().stroke(colorHex == hex ? Color.telefamRed : .gray.opacity(0.3), lineWidth: 2))
                                    .onTapGesture { colorHex = hex }
                            }
                        }
                    }
                }
                Section("Background") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            Button("None") { bgHex = nil }.font(.inter(12, weight: .semibold))
                            ForEach(StoryCatalog.textColors, id: \.self) { hex in
                                Circle().fill(StoryCatalog.color(fromHex: hex)).frame(width: 28, height: 28)
                                    .overlay(Circle().stroke(bgHex == hex ? Color.telefamRed : .gray.opacity(0.3), lineWidth: 2))
                                    .onTapGesture { bgHex = hex }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Text")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !trimmed.isEmpty { onApply(trimmed, fontId, colorHex, bgHex) } else { dismiss() }
                    }
                }
            }
        }
    }
}

private struct StoryStickerSheet: View {
    @State private var query = ""
    @State private var items: [KlipdropItemDTO] = []
    let onSelect: (String) -> Void

    var body: some View {
        NavigationStack {
            VStack {
                TextField("Search stickers", text: $query)
                    .textFieldStyle(.roundedBorder)
                    .padding(.horizontal)
                ScrollView {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 4), spacing: 10) {
                        ForEach(items) { item in
                            AsyncImage(url: URL(string: item.preview)) { phase in
                                if let img = phase.image { img.resizable().scaledToFit() }
                            }
                            .frame(height: 68)
                            .onTapGesture { onSelect(item.preview) }
                        }
                    }
                    .padding()
                }
            }
            .navigationTitle("Stickers")
            .task(id: query) {
                items = await KlipdropClient.shared.search(type: "stickers", query: query.isEmpty ? "happy" : query)
            }
        }
    }
}

private struct StoryMusicSheet: View {
    @ObservedObject var authClient: TelefamAuthClient
    @ObservedObject var store: StoriesStore
    let selected: StoryMusicTrackDTO?
    let onSelect: (StoryMusicTrackDTO?) -> Void

    @State private var query = ""
    @State private var tracks: [StoryMusicTrackDTO] = []
    @State private var player: AVPlayer?
    @State private var playingId: String?

    var body: some View {
        NavigationStack {
            List {
                if selected != nil {
                    Button("Remove", role: .destructive) { onSelect(nil) }
                }
                ForEach(tracks) { track in
                    HStack {
                        AsyncImage(url: track.artworkUrl.flatMap(URL.init(string:))) { p in
                            if let img = p.image { img.resizable().scaledToFill() } else { Color.gray.opacity(0.3) }
                        }
                        .frame(width: 44, height: 44).clipShape(RoundedRectangle(cornerRadius: 8))
                        VStack(alignment: .leading) {
                            Text(track.title).font(.inter(14, weight: .semibold)).lineLimit(1)
                            Text(track.artist).font(.inter(12, weight: .regular)).foregroundColor(.secondary).lineLimit(1)
                        }
                        Spacer()
                        Button {
                            if playingId == track.trackId {
                                player?.pause(); playingId = nil
                            } else if let url = URL(string: track.previewUrl) {
                                player = AVPlayer(url: url); player?.play(); playingId = track.trackId
                            }
                        } label: {
                            Image(systemName: playingId == track.trackId ? "pause.fill" : "play.fill")
                                .foregroundColor(playingId == track.trackId ? .telefamRed : .primary)
                        }
                        .buttonStyle(.borderless)
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { onSelect(track) }
                }
            }
            .searchable(text: $query, prompt: "Search songs")
            .navigationTitle("Add Music")
            .task(id: query) {
                tracks = await store.searchMusic(authClient: authClient, query: query)
            }
            .onDisappear { player?.pause() }
        }
    }
}

struct StoryPrivacyPickerSheet: View {
    @State var visibility: StoryVisibility
    @State var selectedIds: Set<String>
    let friends: [StoryAudienceMemberDTO]
    let onApply: (StoryVisibility, Set<String>) -> Void

    var body: some View {
        NavigationStack {
            List {
                ForEach(StoryVisibility.allCases, id: \.self) { vis in
                    HStack {
                        Text(vis.label).font(.inter(15, weight: .semibold))
                        Spacer()
                        if visibility == vis {
                            Image(systemName: "checkmark").foregroundColor(.telefamRed)
                        }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { visibility = vis }
                }
                if visibility == .custom {
                    Section("Friends") {
                        ForEach(friends) { member in
                            HStack {
                                Text(member.displayName)
                                Spacer()
                                Image(systemName: selectedIds.contains(member.userId) ? "checkmark.circle.fill" : "circle")
                                    .foregroundColor(selectedIds.contains(member.userId) ? .telefamRed : .secondary)
                            }
                            .contentShape(Rectangle())
                            .onTapGesture {
                                if selectedIds.contains(member.userId) { selectedIds.remove(member.userId) }
                                else { selectedIds.insert(member.userId) }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Share to")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { onApply(visibility, selectedIds) }
                }
            }
        }
    }
}

private extension Array {
    subscript(safe index: Int) -> Element? {
        indices.contains(index) ? self[index] : nil
    }
}
