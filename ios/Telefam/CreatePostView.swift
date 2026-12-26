import AVFoundation
import PhotosUI
import SwiftUI
import UIKit

/// Create Post screen matching reference Image 1 & Upload Progress matching Image 2 (iOS 16+).
struct CreatePostViewIOS: View {
    let displayName: String
    let avatar: UIImage?
    let isVerified: Bool
    @ObservedObject var uploadService: PostUploadServiceIOS
    let onClose: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var caption: String = ""
    @FocusState private var composerFocused: Bool
    @State private var selectedBgId: String = "none"
    @State private var selectedFontId: String = "inter"
    @State private var visibility: PostVisibilityIOS = .pub
    @State private var allowComments: Bool = true
    @State private var commentAudience: CommentAudienceIOS = .everyone
    @State private var allowDownloads: Bool = true
    @State private var aiContent: Bool = false

    @State private var selectedPhotoItems: [PhotosPickerItem] = []
    @State private var photoDatas: [Data] = []
    @State private var selectedVideoItem: PhotosPickerItem? = nil
    @State private var videoURL: URL? = nil
    @State private var videoDurationMs: Int64 = 0
    @State private var trimStartSec: Double = 0
    @State private var trimEndSec: Double = 10
    @State private var autoTrimmed: Bool = false
    @State private var coverFrameMs: Int64 = 0
    @State private var customThumbItem: PhotosPickerItem? = nil
    @State private var customThumbData: Data? = nil

    @State private var selectedSong: PostAudioTrackIOS? = nil
    @State private var showVisibilitySheet = false
    @State private var showSongSheet = false
    @State private var showEmojiSheet = false
    @State private var showProgressScreen = false
    @State private var mentionCandidates: [PostMentionCandidateIOS] = []
    @State private var animatedPlaceholder = "What's on your mind?"

    private let prompts = [
        "What's on your mind?",
        "Share a story with #Telefam...",
        "Tag friends with @username...",
        "Post a vibe or drop a song..."
    ]

    private var hasMedia: Bool { !photoDatas.isEmpty || videoURL != nil }
    private var effectiveBg: PostBackgroundSpecIOS {
        if hasMedia || caption.count > PostUploadServiceIOS.maxBgCaptionLength {
            return PostBackgroundSpecIOS.all[0]
        }
        return PostBackgroundSpecIOS.all.first(where: { $0.id == selectedBgId }) ?? PostBackgroundSpecIOS.all[0]
    }
    private var activeFont: PostFontSpecIOS {
        PostFontSpecIOS.all.first(where: { $0.id == selectedFontId }) ?? PostFontSpecIOS.all[0]
    }

    var body: some View {
        if showProgressScreen {
            PostUploadProgressViewIOS(
                service: uploadService,
                onBack: { showProgressScreen = false; onClose() },
                onDone: { uploadService.reset(); showProgressScreen = false; onClose() }
            )
        } else {
            composerBody
        }
    }

    private var composerBody: some View {
        let cardBg = colorScheme == .dark ? Color(red: 0.07, green: 0.07, blue: 0.09) : Color.white
        let border = colorScheme == .dark ? Color.white.opacity(0.14) : Color.black.opacity(0.1)

        return VStack(spacing: 0) {
            // Header matching Image 1
            HStack(spacing: 10) {
                Button(action: onClose) {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 19, weight: .semibold))
                        .foregroundColor(.primary)
                        .frame(width: 44, height: 44)
                }
                Text("Create Post")
                    .font(.inter(20, weight: .bold))
                    .foregroundColor(.primary)
                Spacer()
            }
            .padding(.horizontal, 10)

            ScrollView {
                VStack(spacing: 14) {
                    // Author + visibility row
                    HStack(spacing: 12) {
                        if let img = avatar {
                            Image(uiImage: img)
                                .resizable()
                                .scaledToFill()
                                .frame(width: 48, height: 48)
                                .clipShape(Circle())
                        } else {
                            Circle()
                                .fill(Color.telefamRed.opacity(0.16))
                                .frame(width: 48, height: 48)
                                .overlay(Text(String(displayName.prefix(1)).uppercased()).foregroundColor(.telefamRed).font(.inter(18, weight: .bold)))
                        }
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 5) {
                                Text(displayName.isEmpty ? "Telefam" : displayName)
                                    .font(.inter(16, weight: .bold))
                                if isVerified {
                                    Image(systemName: "checkmark.seal.fill")
                                        .font(.system(size: 14))
                                        .foregroundColor(.telefamRed)
                                }
                            }
                            Button(action: { showVisibilitySheet = true }) {
                                HStack(spacing: 4) {
                                    Text(visibility.label)
                                    Image(systemName: visibility.iconName)
                                    Image(systemName: "chevron.down")
                                }
                                .font(.inter(12, weight: .medium))
                                .foregroundColor(.secondary)
                            }
                        }
                        Spacer()
                    }

                    // Composer box with auto-typing placeholder
                    VStack(spacing: 6) {
                        ZStack(alignment: effectiveBg.isNone ? .topLeading : .center) {
                            if caption.isEmpty {
                                Text(animatedPlaceholder)
                                    .font(.system(size: effectiveBg.isNone ? 17 : 22, weight: effectiveBg.isNone ? .regular : .bold, design: activeFont.design))
                                    .foregroundColor(effectiveBg.isNone ? .secondary : effectiveBg.textColor.opacity(0.72))
                                    .multilineTextAlignment(effectiveBg.isNone ? .leading : .center)
                                    .padding(.top, effectiveBg.isNone ? 8 : 0)
                            }
                            let editorBaseFont = Font.system(size: effectiveBg.isNone ? 16.5 : 22, weight: effectiveBg.isNone ? .regular : .bold, design: activeFont.design)
                            TextEditor(text: $caption)
                                .font(activeFont.italic ? editorBaseFont.italic() : editorBaseFont)
                                .foregroundColor(effectiveBg.isNone ? .primary : effectiveBg.textColor)
                                .multilineTextAlignment(effectiveBg.isNone ? .leading : .center)
                                .scrollContentBackground(.hidden)
                                .frame(minHeight: effectiveBg.isNone ? 92 : 136)
                                .focused($composerFocused)
                                .onChange(of: caption) { next in
                                    if next.count > PostUploadServiceIOS.maxCaptionLength {
                                        caption = String(next.prefix(PostUploadServiceIOS.maxCaptionLength))
                                    }
                                    if next.count > PostUploadServiceIOS.maxBgCaptionLength && selectedBgId != "none" {
                                        selectedBgId = "none"
                                    }
                                    updateMentionLookup(for: next)
                                }
                        }
                        HStack {
                            Button(action: { showEmojiSheet = true }) {
                                Image(systemName: "face.smiling")
                                    .font(.system(size: 20))
                                    .foregroundColor(effectiveBg.isNone ? .secondary : effectiveBg.textColor.opacity(0.8))
                                    .frame(width: 40, height: 40)
                            }
                            Spacer()
                            let limit = effectiveBg.isNone ? PostUploadServiceIOS.maxCaptionLength : PostUploadServiceIOS.maxBgCaptionLength
                            Text("\(caption.count)/\(limit)")
                                .font(.inter(12, weight: .medium))
                                .foregroundColor(effectiveBg.isNone ? .secondary : effectiveBg.textColor.opacity(0.8))
                        }
                    }
                    .padding(14)
                    .background(
                        Group {
                            if effectiveBg.isNone {
                                RoundedRectangle(cornerRadius: 16).fill(cardBg)
                            } else {
                                RoundedRectangle(cornerRadius: 16).fill(LinearGradient(colors: effectiveBg.colors, startPoint: .topLeading, endPoint: .bottomTrailing))
                            }
                        }
                    )
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(border, lineWidth: 1))

                    // Live @mention friends dropdown
                    if !mentionCandidates.isEmpty {
                        VStack(spacing: 0) {
                            ForEach(mentionCandidates.prefix(5)) { user in
                                Button {
                                    applyMention(user.username)
                                } label: {
                                    HStack(spacing: 10) {
                                        Text(user.displayName).font(.inter(14, weight: .semibold)).foregroundColor(.primary)
                                        Text("@\(user.username)").font(.inter(13, weight: .regular)).foregroundColor(.secondary)
                                        Spacer()
                                    }
                                    .padding(.horizontal, 12)
                                    .frame(height: 44)
                                }
                            }
                        }
                        .background(cardBg)
                        .cornerRadius(12)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(border, lineWidth: 1))
                    }

                    // Side-by-side Add Photos / Add Video matching Image 1
                    HStack(spacing: 12) {
                        PhotosPicker(selection: $selectedPhotoItems, maxSelectionCount: 20, matching: .images) {
                            HStack(spacing: 8) {
                                Image(systemName: "photo")
                                Text(photoDatas.isEmpty ? "Add Photos" : "Photos (\(photoDatas.count)/20)")
                            }
                            .font(.inter(14, weight: .semibold))
                            .foregroundColor(.primary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .background(cardBg)
                            .cornerRadius(14)
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(border, lineWidth: 1))
                        }
                        .onChange(of: selectedPhotoItems) { items in
                            Task {
                                videoURL = nil
                                selectedBgId = "none"
                                var loaded: [Data] = []
                                for item in items.prefix(20) {
                                    if let d = try? await item.loadTransferable(type: Data.self) { loaded.append(d) }
                                }
                                photoDatas = loaded
                            }
                        }

                        PhotosPicker(selection: $selectedVideoItem, matching: .videos) {
                            HStack(spacing: 8) {
                                Image(systemName: "play")
                                Text(videoURL == nil ? "Add Video" : "Replace Video")
                            }
                            .font(.inter(14, weight: .semibold))
                            .foregroundColor(.primary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .background(cardBg)
                            .cornerRadius(14)
                            .overlay(RoundedRectangle(cornerRadius: 14).stroke(border, lineWidth: 1))
                        }
                        .onChange(of: selectedVideoItem) { item in
                            Task { await loadSelectedVideo(item) }
                        }
                    }

                    // Attached photos strip
                    if !photoDatas.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Array(photoDatas.enumerated()), id: \.offset) { idx, data in
                                    if let ui = UIImage(data: data) {
                                        ZStack(alignment: .topTrailing) {
                                            Image(uiImage: ui)
                                                .resizable()
                                                .scaledToFill()
                                                .frame(width: 88, height: 88)
                                                .clipShape(RoundedRectangle(cornerRadius: 12))
                                            Button {
                                                photoDatas.remove(at: idx)
                                            } label: {
                                                Image(systemName: "xmark.circle.fill")
                                                    .foregroundColor(.white)
                                                    .padding(4)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Attached video trim + custom thumbnail card
                    if videoURL != nil {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Label(autoTrimmed ? "Auto-trimmed to 200 MB" : "Trim video", systemImage: "scissors")
                                    .font(.inter(13, weight: .semibold))
                                    .foregroundColor(autoTrimmed ? .telefamRed : .primary)
                                Spacer()
                                Button("Remove") { videoURL = nil; customThumbData = nil }
                                    .font(.inter(12, weight: .semibold))
                                    .foregroundColor(.secondary)
                            }
                            let maxSec = max(1.0, Double(videoDurationMs) / 1000.0)
                            VStack(spacing: 4) {
                                Slider(value: $trimStartSec, in: 0...max(0.5, trimEndSec - 0.5))
                                    .tint(.telefamRed)
                                Slider(value: $trimEndSec, in: min(maxSec, trimStartSec + 0.5)...maxSec)
                                    .tint(.telefamRed)
                            }
                            PhotosPicker(selection: $customThumbItem, matching: .images) {
                                Label(customThumbData == nil ? "Upload cover" : "Cover selected", systemImage: "photo.badge.plus")
                                    .font(.inter(13, weight: .semibold))
                                    .foregroundColor(.primary)
                                    .padding(.horizontal, 12)
                                    .frame(height: 40)
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(border, lineWidth: 1))
                            }
                            .onChange(of: customThumbItem) { item in
                                Task { customThumbData = try? await item?.loadTransferable(type: Data.self) }
                            }
                        }
                        .padding(12)
                        .background(cardBg)
                        .cornerRadius(14)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(border, lineWidth: 1))
                    }

                    // Background selector (text-only posts)
                    if !hasMedia {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Image(systemName: "paintpalette.fill")
                                Text("Background").font(.inter(15, weight: .bold))
                                Spacer()
                                Image(systemName: "chevron.right").foregroundColor(.secondary)
                            }
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 10) {
                                    ForEach(PostBackgroundSpecIOS.all) { bg in
                                        let selected = selectedBgId == bg.id
                                        ZStack {
                                            if bg.isNone {
                                                RoundedRectangle(cornerRadius: 12).fill(Color.black.opacity(0.6))
                                                if selected { Image(systemName: "checkmark").foregroundColor(.white) }
                                            } else {
                                                RoundedRectangle(cornerRadius: 12).fill(LinearGradient(colors: bg.colors, startPoint: .topLeading, endPoint: .bottomTrailing))
                                            }
                                        }
                                        .frame(width: 56, height: 56)
                                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(selected ? Color.telefamRed : border, lineWidth: selected ? 2.2 : 1))
                                        .onTapGesture {
                                            selectedBgId = (bg.isNone || caption.count <= PostUploadServiceIOS.maxBgCaptionLength) ? bg.id : "none"
                                        }
                                    }
                                }
                            }
                        }
                        .padding(14)
                        .background(cardBg)
                        .cornerRadius(18)
                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(border, lineWidth: 1))
                    }

                    // Fonts selector
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Text("T").font(.system(size: 19, weight: .bold, design: .serif))
                            Text("Fonts").font(.inter(15, weight: .bold))
                            Spacer()
                            Image(systemName: "chevron.right").foregroundColor(.secondary)
                        }
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 10) {
                                ForEach(PostFontSpecIOS.all) { spec in
                                    let selected = selectedFontId == spec.id
                                    let swatchFont = Font.system(size: 20, weight: spec.weight, design: spec.design)
                                    Text("Aa")
                                        .font(spec.italic ? swatchFont.italic() : swatchFont)
                                        .frame(width: 62, height: 52)
                                        .background(selected ? Color.telefamRed.opacity(0.14) : Color.clear)
                                        .cornerRadius(12)
                                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(selected ? Color.telefamRed : border, lineWidth: selected ? 1.8 : 1))
                                        .onTapGesture { selectedFontId = spec.id }
                                }
                            }
                        }
                    }
                    .padding(14)
                    .background(cardBg)
                    .cornerRadius(18)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(border, lineWidth: 1))

                    // Settings card matching Image 1
                    VStack(spacing: 10) {
                        HStack {
                            Image(systemName: "gearshape.fill")
                            Text("Settings").font(.inter(15, weight: .bold))
                            Spacer()
                            Image(systemName: "chevron.right").foregroundColor(.secondary)
                        }
                        Button { showVisibilitySheet = true } label: {
                            HStack {
                                Image(systemName: "lock").foregroundColor(.secondary)
                                Text("Who can see this post?").foregroundColor(.primary)
                                Spacer()
                                Text(visibility.label).foregroundColor(.secondary)
                                Image(systemName: "chevron.right").font(.system(size: 12)).foregroundColor(.secondary)
                            }
                            .frame(minHeight: 42)
                        }
                        Toggle(isOn: $allowComments) {
                            Label("Allow comments", systemImage: "bubble.left")
                        }.tint(.telefamRed)
                        Toggle(isOn: $allowDownloads) {
                            Label("Allow downloads", systemImage: "arrow.down.square")
                        }.tint(.telefamRed)
                        Toggle(isOn: $aiContent) {
                            Label("AI-generated content", systemImage: "sparkles")
                        }.tint(.telefamRed)
                        Divider()
                        Button { showSongSheet = true } label: {
                            HStack {
                                Image(systemName: "music.note").foregroundColor(.secondary)
                                Text("Add song").foregroundColor(.primary)
                                Spacer()
                                Text(selectedSong?.title ?? "Search").foregroundColor(.secondary).lineLimit(1)
                                Image(systemName: "chevron.right").font(.system(size: 12)).foregroundColor(.secondary)
                            }
                            .frame(minHeight: 42)
                        }
                    }
                    .padding(14)
                    .background(cardBg)
                    .cornerRadius(18)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(border, lineWidth: 1))
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            }

            // Bottom pinned red pill Post button matching Image 1
            Button {
                let bg = effectiveBg.isNone ? nil : effectiveBg.id
                uploadService.startPostUpload(
                    caption: caption.trimmingCharacters(in: .whitespacesAndNewlines),
                    backgroundId: bg,
                    fontId: selectedFontId,
                    visibility: visibility,
                    allowComments: allowComments,
                    commentAudience: commentAudience,
                    allowDownloads: allowDownloads,
                    aiLabeled: aiContent,
                    song: selectedSong,
                    photoDatas: photoDatas,
                    videoURL: videoURL,
                    videoDurationMs: videoDurationMs,
                    trimStartMs: Int64(trimStartSec * 1000),
                    trimEndMs: Int64(trimEndSec * 1000),
                    autoTrimmed: autoTrimmed,
                    coverFrameMs: coverFrameMs,
                    customThumbData: customThumbData
                )
                showProgressScreen = true
            } label: {
                Text("Post")
                    .font(.inter(17, weight: .bold))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .background(Color.telefamRed)
                    .clipShape(Capsule())
            }
            .disabled(caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !hasMedia)
            .opacity(caption.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !hasMedia ? 0.45 : 1.0)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(colorScheme == .dark ? Color(red: 0.02, green: 0.02, blue: 0.03) : Color.white)
        .task(id: caption.isEmpty && !composerFocused) {
            guard caption.isEmpty && !composerFocused else {
                animatedPlaceholder = "What's on your mind?"
                return
            }
            var idx = 0
            while !Task.isCancelled {
                let target = prompts[idx % prompts.count]
                for count in 1...target.count {
                    animatedPlaceholder = String(target.prefix(count))
                    try? await Task.sleep(nanoseconds: 55_000_000)
                }
                try? await Task.sleep(nanoseconds: 1_300_000_000)
                for count in stride(from: target.count, through: 1, by: -1) {
                    animatedPlaceholder = String(target.prefix(count))
                    try? await Task.sleep(nanoseconds: 28_000_000)
                }
                idx += 1
            }
        }
        .sheet(isPresented: $showVisibilitySheet) {
            NavigationStack {
                List(PostVisibilityIOS.allCases) { opt in
                    Button {
                        visibility = opt
                        showVisibilitySheet = false
                    } label: {
                        HStack {
                            Label(opt.label, systemImage: opt.iconName).foregroundColor(.primary)
                            Spacer()
                            if opt == visibility { Image(systemName: "checkmark").foregroundColor(.telefamRed) }
                        }
                    }
                }
                .navigationTitle("Who can see this post?")
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.height(290)])
        }
        .sheet(isPresented: $showEmojiSheet) {
            let emojis = ["😀","😂","🥰","😍","🔥","❤️","👍","👏","🎉","✨","💯","🙌","😎","🥳","🤩","🎵","📸","🎬"]
            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 6), spacing: 14) {
                ForEach(emojis, id: \.self) { e in
                    Button(e) { caption += e; showEmojiSheet = false }.font(.system(size: 28))
                }
            }
            .padding(20)
            .presentationDetents([.height(220)])
        }
        .sheet(isPresented: $showSongSheet) {
            PostSongPickerSheetIOS(service: uploadService) { track in
                selectedSong = track
                showSongSheet = false
            }
        }
    }

    private func loadSelectedVideo(_ item: PhotosPickerItem?) async {
        guard let item = item, let data = try? await item.loadTransferable(type: Data.self) else { return }
        let tempURL = FileManager.default.temporaryDirectory.appendingPathComponent("post_video_\(UUID().uuidString).mp4")
        try? data.write(to: tempURL)
        let asset = AVURLAsset(url: tempURL)
        let loadedDuration = try? await asset.load(.duration)
        let dur = loadedDuration.map { CMTimeGetSeconds($0) } ?? 5.0
        let durMs = max(1_000, Int64((dur.isFinite ? dur : 5.0) * 1000.0))
        let (endMs, trimmed) = PostUploadServiceIOS.computeAutoTrimEndMs(fileSizeBytes: Int64(data.count), durationMs: durMs)
        photoDatas = []
        selectedBgId = "none"
        videoURL = tempURL
        videoDurationMs = durMs
        trimStartSec = 0
        trimEndSec = Double(endMs) / 1000.0
        autoTrimmed = trimmed
    }

    private func updateMentionLookup(for text: String) {
        guard let lastWord = text.split(whereSeparator: { $0.isWhitespace }).last, lastWord.hasPrefix("@") else {
            mentionCandidates = []
            return
        }
        let q = String(lastWord.dropFirst())
        Task { mentionCandidates = await uploadService.searchMentions(query: q) }
    }

    private func applyMention(_ username: String) {
        if let range = caption.range(of: "@[^\\s]*$", options: .regularExpression) {
            caption.replaceSubrange(range, with: "@\(username) ")
        }
        mentionCandidates = []
    }
}

/// Exact match to reference Image 2 on iOS.
struct PostUploadProgressViewIOS: View {
    @ObservedObject var service: PostUploadServiceIOS
    let onBack: () -> Void
    let onDone: () -> Void
    @State private var spin = false

    var body: some View {
        let s = service.state
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button(action: onBack) {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 19, weight: .semibold))
                        .foregroundColor(.primary)
                        .frame(width: 44, height: 44)
                }
                (Text("Tele").foregroundColor(.primary) + Text("fam").foregroundColor(.telefamRed))
                    .font(.inter(21, weight: .bold))
                Spacer()
            }
            .padding(.horizontal, 12)

            Spacer()

            ZStack {
                Circle()
                    .stroke(Color.gray.opacity(0.25), lineWidth: 10)
                    .frame(width: 184, height: 184)
                Circle()
                    .trim(from: 0, to: max(0.12, CGFloat(s.overallProgress)))
                    .stroke(Color.telefamRed, style: StrokeStyle(lineWidth: 10, lineCap: .round))
                    .frame(width: 184, height: 184)
                    .rotationEffect(.degrees(spin && s.overallProgress < 0.99 ? 270 : -90))
                    .animation(.linear(duration: 1.4).repeatForever(autoreverses: false), value: spin)

                Circle()
                    .fill(Color.telefamRed)
                    .frame(width: 82, height: 82)
                    .shadow(color: Color.telefamRed.opacity(0.55), radius: 18)
                Image(systemName: s.publishingDone ? "checkmark" : "paperplane.fill")
                    .font(.system(size: 30, weight: .bold))
                    .foregroundColor(.white)
            }

            Spacer().frame(height: 28)

            Text(s.publishingDone ? "Posted!" : "Posting your content...")
                .font(.inter(23, weight: .bold))
            Text(s.publishingDone ? "Your post is live" : "Please wait while we publish your post")
                .font(.inter(14, weight: .regular))
                .foregroundColor(.secondary)
                .padding(.top, 4)

            Spacer().frame(height: 30)

            VStack(spacing: 0) {
                stepRow("Uploading media", s.uploadSubtitle, done: s.uploadDone, active: !s.uploadDone)
                Divider()
                stepRow("Processing content", s.processingSubtitle, done: s.processingDone, active: s.processingActive && !s.processingDone)
                Divider()
                stepRow("Publishing post", s.publishingSubtitle, done: s.publishingDone, active: s.publishingActive && !s.publishingDone)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 8)
            .background(Color.secondary.opacity(0.1))
            .cornerRadius(18)
            .padding(.horizontal, 20)

            Spacer().frame(height: 26)

            if s.publishingDone {
                Button(action: onDone) {
                    Text("Done")
                        .font(.inter(16, weight: .bold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(Color.telefamRed)
                        .clipShape(Capsule())
                }
                .padding(.horizontal, 20)
            } else {
                HStack(spacing: 8) {
                    ProgressView().tint(.telefamRed).scaleEffect(0.8)
                    Text(s.chipLabel).font(.inter(13, weight: .medium)).foregroundColor(.secondary)
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 10)
                .background(Color.secondary.opacity(0.12))
                .clipShape(Capsule())
            }

            Spacer()
        }
        .onAppear { spin = true }
        .sheet(isPresented: Binding(
            get: { service.state.publishState == "DUPLICATE_REVIEW" && service.state.duplicateMatch != nil },
            set: { _ in }
        )) {
            if let dup = service.state.duplicateMatch, let pid = service.state.postId {
                DuplicateMatchSheetIOS(match: dup) { action, reason in
                    Task { await service.resolveDuplicate(postId: pid, action: action, appealReason: reason) }
                }
                .interactiveDismissDisabled(true)
            }
        }
    }

    private func stepRow(_ title: String, _ sub: String, done: Bool, active: Bool) -> some View {
        HStack(spacing: 14) {
            ZStack {
                if done {
                    Circle().fill(Color.telefamRed).frame(width: 34, height: 34)
                    Image(systemName: "checkmark").font(.system(size: 15, weight: .bold)).foregroundColor(.white)
                } else if active {
                    ProgressView().tint(.telefamRed).frame(width: 34, height: 34)
                } else {
                    Circle().stroke(Color.gray.opacity(0.45), lineWidth: 1.6).frame(width: 34, height: 34)
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.inter(15, weight: .semibold))
                Text(sub).font(.inter(12, weight: .regular)).foregroundColor(.secondary)
            }
            Spacer()
        }
        .padding(.vertical, 14)
    }
}

private struct DuplicateMatchSheetIOS: View {
    let match: DuplicateMatchIOS
    let onResolve: (String, String) -> Void
    @State private var showAppeal = false
    @State private var reason = ""

    var body: some View {
        VStack(spacing: 14) {
            HStack {
                Image(systemName: "exclamationmark.circle.fill").foregroundColor(.telefamRed)
                Text(match.matchType == "EXACT" ? "Exact match found" : "Similar content found")
                    .font(.inter(17, weight: .bold))
                Spacer()
            }
            if let thumb = match.originalPreviewThumbUrl, let url = URL(string: thumb) {
                AsyncImage(url: url) { img in
                    img.resizable().scaledToFill()
                } placeholder: { Color.gray.opacity(0.2) }
                .frame(height: 160)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            HStack(spacing: 10) {
                if let av = match.originalOwnerAvatarUrl, let url = URL(string: av) {
                    AsyncImage(url: url) { img in img.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.2) }
                        .frame(width: 38, height: 38).clipShape(Circle())
                }
                VStack(alignment: .leading) {
                    Text(match.originalOwnerDisplayName).font(.inter(14, weight: .semibold))
                    Text("@\(match.originalOwnerUsername)").font(.inter(12, weight: .regular)).foregroundColor(.secondary)
                }
                Spacer()
            }
            if showAppeal {
                TextField("Reason for appeal", text: $reason)
                    .textFieldStyle(.roundedBorder)
                HStack {
                    Button("Cancel") { showAppeal = false }.frame(maxWidth: .infinity)
                    Button("Submit appeal") { onResolve("APPEAL", reason) }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(Color.telefamRed)
                        .foregroundColor(.white)
                        .clipShape(Capsule())
                }
            } else {
                Button("Post anyway") { onResolve("POST_ANYWAY", "") }
                    .font(.inter(15, weight: .semibold))
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(Color.telefamRed)
                    .clipShape(Capsule())
                HStack(spacing: 10) {
                    Button("Appeal") { showAppeal = true }
                        .frame(maxWidth: .infinity).frame(height: 44)
                        .overlay(Capsule().stroke(Color.gray.opacity(0.4)))
                    Button("Remove") { onResolve("REMOVE", "") }
                        .foregroundColor(.telefamRed)
                        .frame(maxWidth: .infinity).frame(height: 44)
                        .overlay(Capsule().stroke(Color.gray.opacity(0.4)))
                }
            }
        }
        .padding(20)
        .presentationDetents([.medium])
    }
}

private struct PostSongPickerSheetIOS: View {
    @ObservedObject var service: PostUploadServiceIOS
    let onSelect: (PostAudioTrackIOS) -> Void
    @State private var query = ""
    @State private var tracks: [PostAudioTrackIOS] = []

    var body: some View {
        NavigationStack {
            List(tracks) { track in
                Button { onSelect(track) } label: {
                    VStack(alignment: .leading) {
                        Text(track.title).font(.inter(15, weight: .semibold)).foregroundColor(.primary)
                        Text(track.isOriginalSound == true ? "\(track.artist) · Telefam sound" : track.artist)
                            .font(.inter(12, weight: .regular)).foregroundColor(.secondary)
                    }
                }
            }
            .searchable(text: $query, prompt: "Search songs or sounds")
            .navigationTitle("Add song")
            .navigationBarTitleDisplayMode(.inline)
            .task(id: query) {
                tracks = await service.searchAudio(query: query)
            }
        }
    }
}
