import Foundation
import SwiftUI
import AVFoundation

enum StoryMode: String, CaseIterable {
    case photos, videos, text, camera
}

enum StoryVisibility: String, Codable, CaseIterable {
    case `public` = "PUBLIC"
    case friends = "FRIENDS"
    case custom = "CUSTOM"

    var label: String {
        switch self {
        case .public: return "Public"
        case .friends: return "Friends"
        case .custom: return "Custom"
        }
    }
}

enum StoryUploadState: Equatable {
    case idle
    case uploading(progress: Double, coverImage: UIImage?)
    case processing(coverImage: UIImage?)
    case uploaded
    case failed(message: String, coverImage: UIImage?)
}

struct StoryTextBackground: Identifiable {
    let id: String
    let start: Color
    let end: Color
}

enum StoryCatalog {
    static let maxPhotos = 10
    static let maxVideoBytes: Int64 = 50 * 1024 * 1024
    static let maxVideoDurationSec: Double = 120.0
    static let minOverlayScale: CGFloat = 0.45
    static let maxOverlayScale: CGFloat = 3.2
    static let expirationOptions = [6, 12, 24]
    static let playbackSpeeds: [Float] = [0.5, 1.0, 1.5, 2.0]

    static let textBackgrounds: [StoryTextBackground] = [
        .init(id: "crimson", start: Color(red: 0.90, green: 0.0, blue: 0.14), end: Color(red: 0.60, green: 0.0, blue: 0.09)),
        .init(id: "midnight", start: Color(red: 0.06, green: 0.09, blue: 0.16), end: Color(red: 0.01, green: 0.02, blue: 0.09)),
        .init(id: "sunset", start: Color(red: 1.0, green: 0.32, blue: 0.18), end: Color(red: 0.87, green: 0.14, blue: 0.46)),
        .init(id: "ocean", start: Color(red: 0.0, green: 0.32, blue: 0.83), end: Color(red: 0.26, green: 0.39, blue: 0.97)),
        .init(id: "emerald", start: Color(red: 0.02, green: 0.37, blue: 0.27), end: Color(red: 0.06, green: 0.73, blue: 0.51)),
        .init(id: "violet", start: Color(red: 0.36, green: 0.13, blue: 0.71), end: Color(red: 0.93, green: 0.28, blue: 0.60)),
        .init(id: "amber", start: Color(red: 0.71, green: 0.33, blue: 0.04), end: Color(red: 0.96, green: 0.62, blue: 0.04)),
        .init(id: "rose", start: Color(red: 0.62, green: 0.09, blue: 0.30), end: Color(red: 0.96, green: 0.25, blue: 0.37)),
        .init(id: "slate", start: Color(red: 0.12, green: 0.16, blue: 0.23), end: Color(red: 0.28, green: 0.33, blue: 0.41)),
        .init(id: "aurora", start: Color(red: 0.05, green: 0.65, blue: 0.91), end: Color(red: 0.55, green: 0.36, blue: 0.96))
    ]

    static let fonts: [(id: String, label: String)] = [
        ("inter", "Inter"),
        ("serif", "Serif"),
        ("mono", "Mono"),
        ("cursive", "Script"),
        ("display", "Bold")
    ]

    static let textColors: [String] = [
        "#FFFFFF", "#000000", "#E60023", "#FF3B30", "#FF9500", "#FFCC00",
        "#34C759", "#00C7BE", "#32ADE6", "#007AFF", "#5856D6", "#AF52DE",
        "#FF2D55", "#64748B", "#FDE047", "#A7F3D0", "#BAE6FD", "#FECDD3"
    ]

    static func background(for id: String?) -> StoryTextBackground {
        textBackgrounds.first(where: { $0.id == id }) ?? textBackgrounds[0]
    }

    static func fontDesign(for id: String?) -> Font.Design {
        switch id {
        case "serif": return .serif
        case "mono": return .monospaced
        case "display": return .rounded
        default: return .default
        }
    }

    static func isValidHttpsLink(_ raw: String) -> Bool {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: trimmed), url.scheme?.lowercased() == "https", let host = url.host, !host.isEmpty else {
            return false
        }
        return true
    }

    static func color(fromHex hex: String?, fallback: Color = .white) -> Color {
        guard let hex, !hex.isEmpty else { return fallback }
        let cleaned = hex.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "#", with: "")
        guard cleaned.count == 6, let val = UInt64(cleaned, radix: 16) else { return fallback }
        return Color(
            red: Double((val >> 16) & 0xFF) / 255.0,
            green: Double((val >> 8) & 0xFF) / 255.0,
            blue: Double(val & 0xFF) / 255.0
        )
    }
}

struct StoryOverlayDTO: Codable, Identifiable, Equatable {
    var id: String
    var type: String // "TEXT" or "STICKER"
    var text: String?
    var fontId: String = "inter"
    var textColorHex: String = "#FFFFFF"
    var bgColorHex: String?
    var stickerUrl: String?
    var x: Double = 0.5
    var y: Double = 0.5
    var scale: Double = 1.0
    var rotationDeg: Double = 0.0
}

struct StoryDraftSlide: Identifiable {
    let id: String = UUID().uuidString
    var mode: StoryMode
    var image: UIImage?
    var videoURL: URL?
    var mimeType: String = "image/jpeg"
    var fileSizeBytes: Int64 = 0
    var naturalWidth: Int = 1080
    var naturalHeight: Int = 1350
    var durationMs: Int64 = 5000
    var trimStartMs: Int64 = 0
    var trimEndMs: Int64 = 5000
    var textBody: String = ""
    var textBgId: String = "crimson"
    var textColorHex: String = "#FFFFFF"
    var textFontId: String = "inter"
    var overlays: [StoryOverlayDTO] = []
}

struct StoryMusicTrackDTO: Codable, Identifiable, Equatable {
    let trackId: String
    let title: String
    let artist: String
    let previewUrl: String
    let artworkUrl: String?
    let durationMs: Int64
    var id: String { trackId }
}

struct StoryItemDTO: Codable, Identifiable, Equatable {
    let id: String
    let storyId: String
    let sortOrder: Int
    let mediaKind: String
    let naturalWidth: Int
    let naturalHeight: Int
    let durationMs: Int64
    let trimStartMs: Int64
    let trimEndMs: Int64
    let mediaUrl: String?
    let hlsUrl: String?
    let audioFallbackUrl: String?
    let thumbnailUrl: String?
    let captionUrl: String?
    let textBody: String?
    let textBgId: String?
    let textColorHex: String?
    let textFontId: String?
    let overlaysJson: String
    let processingState: String
    var isViewed: Bool
    var isLiked: Bool
    var viewsCount: Int64
    var likesCount: Int64
    let createdAtEpochMs: Int64

    var aspectRatio: CGFloat {
        guard naturalWidth > 0 && naturalHeight > 0 else { return 9.0 / 16.0 }
        return min(max(CGFloat(naturalWidth) / CGFloat(naturalHeight), 0.42), 2.4)
    }

    var effectivePlaybackDurationSec: Double {
        if mediaKind == "VIDEO" {
            let span = trimEndMs > trimStartMs ? trimEndMs - trimStartMs : durationMs
            return min(max(Double(span) / 1000.0, 2.0), StoryCatalog.maxVideoDurationSec)
        }
        return 5.0
    }
}

struct StoryGroupDTO: Codable, Identifiable, Equatable {
    let storyId: String
    let ownerId: String
    let ownerDisplayName: String
    let ownerUsername: String
    let ownerAvatarUrl: String?
    let ownerOnline: Bool
    let isOwner: Bool
    let isMutualFriend: Bool
    let isFollowing: Bool
    var visibility: String
    let expiresHours: Int
    let status: String
    let aiLabeled: Bool
    let locationLabel: String?
    let linkUrl: String?
    let linkLabel: String?
    let musicTitle: String?
    let musicArtist: String?
    let musicPreviewUrl: String?
    let musicArtworkUrl: String?
    let createdAtEpochMs: Int64
    let expiresAtEpochMs: Int64
    var allViewed: Bool
    var firstUnseenIndex: Int
    var customAudienceIds: [String]
    var items: [StoryItemDTO]
    var moderationStatus: String?
    var moderationReason: String?
    var moderationCategories: [String]?
    var appealStatus: String?
    var isLocalOptimistic: Bool?

    var id: String { storyId }
    var hasUnseen: Bool { items.contains(where: { !$0.isViewed }) }
    var previewItem: StoryItemDTO? { items.first(where: { !$0.isViewed }) ?? items.first }
    var nextUnseenStartIndex: Int { items.firstIndex(where: { !$0.isViewed }) ?? 0 }
    var isFlagged: Bool { (moderationStatus ?? "").uppercased() == "FLAGGED" }
    var isRemovedByModeration: Bool { (moderationStatus ?? "").uppercased() == "REJECTED" }
    var hasModerationWarning: Bool { isFlagged || isRemovedByModeration }
    var isUploadingLocally: Bool { isLocalOptimistic == true }

    var plainModerationTitle: String {
        let hasVideo = items.contains(where: { $0.mediaKind == "VIDEO" })
        if isRemovedByModeration { return hasVideo ? "Video removed" : "Story removed" }
        return "Content warning"
    }

    var plainModerationNotice: String {
        if let reason = moderationReason, !reason.isEmpty { return reason }
        let hasVideo = items.contains(where: { $0.mediaKind == "VIDEO" })
        if isRemovedByModeration {
            return hasVideo ? "Video removed because of violations" : "Story removed because of violations"
        }
        return hasVideo ? "Video flagged for possible violations" : "Story flagged for possible violations"
    }
}

struct StoryAudienceMemberDTO: Codable, Identifiable, Equatable {
    let userId: String
    let displayName: String
    let username: String
    let avatarUrl: String?
    let isMutualFriend: Bool
    let timestampEpochMs: Int64
    var id: String { userId }
}

private struct StoryFeedResponseDTO: Codable { let items: [StoryGroupDTO] }
private struct StoryAudienceListResponseDTO: Codable { let items: [StoryAudienceMemberDTO] }
private struct StoryMusicSearchResponseDTO: Codable { let items: [StoryMusicTrackDTO] }
private struct PresignRequestDTO: Codable { let mediaKind: String; let mimeType: String; let fileSizeBytes: Int64 }
private struct PresignResponseDTO: Codable { let storageKey: String; let uploadUrl: String }
private struct StoryLikeToggleDTO: Codable { let liked: Bool; let likesCount: Int64 }
private struct StoryReportResponseDTO: Codable { let reportId: String }
private struct StoryAppealRequestDTO: Codable { let note: String }
private struct StoryAppealResponseDTO: Codable { let status: String }

private struct CreateStoryItemWireDTO: Codable {
    let mediaKind: String
    let mimeType: String?
    let fileSizeBytes: Int64
    let naturalWidth: Int
    let naturalHeight: Int
    let durationMs: Int64
    let trimStartMs: Int64
    let trimEndMs: Int64
    let originalStorageKey: String?
    let textBody: String?
    let textBgId: String?
    let textColorHex: String?
    let textFontId: String?
    let overlaysJson: String
}

private struct CreateStoryWireDTO: Codable {
    let visibility: String
    let expiresHours: Int
    let aiLabeledByOwner: Bool
    let locationLabel: String?
    let linkUrl: String?
    let linkLabel: String?
    let musicTrackId: String?
    let musicTitle: String?
    let musicArtist: String?
    let musicPreviewUrl: String?
    let musicArtworkUrl: String?
    let customAudienceIds: [String]
    let items: [CreateStoryItemWireDTO]
}

@MainActor
final class StoriesStore: ObservableObject {
    @Published var allStories: [StoryGroupDTO] = []
    @Published var mutualFriends: [StoryAudienceMemberDTO] = []
    @Published var uploadState: StoryUploadState = .idle
    @Published var isRefreshing = false

    private let cacheKey = "telefam_stories_feed_cache_v1"
    private let etagKey = "telefam_stories_feed_etag_v1"

    init() {
        loadFromCache()
    }

    var rankedHomeStories: [StoryGroupDTO] {
        allStories
            .filter { $0.isOwner || $0.hasUnseen }
            .sorted { lhs, rhs in
                if lhs.isOwner != rhs.isOwner { return lhs.isOwner }
                if lhs.hasUnseen != rhs.hasUnseen { return lhs.hasUnseen }
                if lhs.isMutualFriend != rhs.isMutualFriend { return lhs.isMutualFriend }
                if lhs.isFollowing != rhs.isFollowing { return lhs.isFollowing }
                return lhs.createdAtEpochMs > rhs.createdAtEpochMs
            }
    }

    private func loadFromCache() {
        guard let data = UserDefaults.standard.data(forKey: cacheKey),
              let decoded = try? JSONDecoder().decode(StoryFeedResponseDTO.self, from: data) else { return }
        allStories = decoded.items
        StoryMediaCache.shared.prefetchStories(decoded.items)
    }

    func refreshFeed(authClient: TelefamAuthClient) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/feed?includeSeen=true"),
              var req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        if let etag = UserDefaults.standard.string(forKey: etagKey), !etag.isEmpty {
            req.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        isRefreshing = true
        defer { isRefreshing = false }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse else { return }
            if http.statusCode == 304 {
                StoryMediaCache.shared.prefetchStories(allStories)
                return
            }
            guard http.statusCode == 200 else { return }
            if let etag = http.value(forHTTPHeaderField: "ETag"), !etag.isEmpty {
                UserDefaults.standard.set(etag, forKey: etagKey)
            }
            let decoded = try JSONDecoder().decode(StoryFeedResponseDTO.self, from: data)
            let isUploadingNow: Bool = {
                switch uploadState {
                case .uploading, .processing: return true
                default: return false
                }
            }()
            if isUploadingNow {
                let locals = allStories.filter { $0.isUploadingLocally }
                allStories = locals + decoded.items.filter { $0.isLocalOptimistic != true }
            } else {
                allStories = decoded.items
            }
            UserDefaults.standard.set(data, forKey: cacheKey)
            StoryMediaCache.shared.prefetchStories(allStories)
        } catch {}
    }

    func refreshMutualFriends(authClient: TelefamAuthClient) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/friends"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return }
            mutualFriends = try JSONDecoder().decode(StoryAudienceListResponseDTO.self, from: data).items
        } catch {}
    }

    func searchMusic(authClient: TelefamAuthClient, query: String) async -> [StoryMusicTrackDTO] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "afrobeats" : query
        var comps = URLComponents(string: "\(authClient.baseURLString)/v1/stories/music/search")
        comps?.queryItems = [URLQueryItem(name: "q", value: q)]
        guard let url = comps?.url, let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return [] }
            return try JSONDecoder().decode(StoryMusicSearchResponseDTO.self, from: data).items
        } catch {
            return []
        }
    }

    func uploadStory(
        authClient: TelefamAuthClient,
        slides: [StoryDraftSlide],
        visibility: StoryVisibility,
        expiresHours: Int,
        aiLabeled: Bool,
        locationLabel: String?,
        linkUrl: String?,
        linkLabel: String?,
        musicTrack: StoryMusicTrackDTO?,
        customAudienceIds: [String],
        ownerId: String = "me",
        ownerDisplayName: String = "You",
        ownerUsername: String = "you"
    ) {
        let cover = slides.first?.image
        let localStoryId = "local_\(UUID().uuidString)"
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        // Insert optimistic local owner story immediately for zero-wait preview
        let optimisticItems: [StoryItemDTO] = slides.enumerated().map { idx, slide in
            let kind: String = {
                switch slide.mode {
                case .text: return "TEXT"
                case .videos: return "VIDEO"
                default: return slide.videoURL != nil ? "VIDEO" : "PHOTO"
                }
            }()
            let overlaysData = (try? JSONEncoder().encode(slide.overlays)) ?? Data("[]".utf8)
            let overlaysJson = String(data: overlaysData, encoding: .utf8) ?? "[]"
            let localMediaUrl: String? = {
                if kind == "VIDEO" { return slide.videoURL?.absoluteString }
                if kind == "PHOTO", let img = slide.image, let jpeg = img.jpegData(compressionQuality: 0.78) {
                    let tempURL = FileManager.default.temporaryDirectory.appendingPathComponent("story_local_\(localStoryId)_\(idx).jpg")
                    try? jpeg.write(to: tempURL)
                    return tempURL.absoluteString
                }
                return nil
            }()
            return StoryItemDTO(
                id: "\(localStoryId)_\(idx)",
                storyId: localStoryId,
                sortOrder: idx,
                mediaKind: kind,
                naturalWidth: slide.naturalWidth,
                naturalHeight: slide.naturalHeight,
                durationMs: slide.durationMs,
                trimStartMs: slide.trimStartMs,
                trimEndMs: slide.trimEndMs,
                mediaUrl: localMediaUrl,
                hlsUrl: nil,
                audioFallbackUrl: nil,
                thumbnailUrl: kind == "PHOTO" ? localMediaUrl : nil,
                captionUrl: nil,
                textBody: slide.textBody.isEmpty ? nil : slide.textBody,
                textBgId: slide.textBgId,
                textColorHex: slide.textColorHex,
                textFontId: slide.textFontId,
                overlaysJson: overlaysJson,
                processingState: "UPLOADING",
                isViewed: false,
                isLiked: false,
                viewsCount: 0,
                likesCount: 0,
                createdAtEpochMs: nowMs
            )
        }
        let optimisticGroup = StoryGroupDTO(
            storyId: localStoryId,
            ownerId: ownerId,
            ownerDisplayName: ownerDisplayName.isEmpty ? "You" : ownerDisplayName,
            ownerUsername: ownerUsername.isEmpty ? "you" : ownerUsername,
            ownerAvatarUrl: nil,
            ownerOnline: true,
            isOwner: true,
            isMutualFriend: false,
            isFollowing: false,
            visibility: visibility.rawValue,
            expiresHours: expiresHours,
            status: "UPLOADING",
            aiLabeled: aiLabeled,
            locationLabel: locationLabel?.isEmpty == true ? nil : locationLabel,
            linkUrl: (linkUrl.map(StoryCatalog.isValidHttpsLink) == true) ? linkUrl : nil,
            linkLabel: linkLabel?.isEmpty == true ? nil : linkLabel,
            musicTitle: musicTrack?.title,
            musicArtist: musicTrack?.artist,
            musicPreviewUrl: musicTrack?.previewUrl,
            musicArtworkUrl: musicTrack?.artworkUrl,
            createdAtEpochMs: nowMs,
            expiresAtEpochMs: nowMs + Int64(expiresHours) * 3_600_000,
            allViewed: false,
            firstUnseenIndex: 0,
            customAudienceIds: customAudienceIds,
            items: optimisticItems,
            moderationStatus: nil,
            moderationReason: nil,
            moderationCategories: nil,
            appealStatus: nil,
            isLocalOptimistic: true
        )
        allStories = [optimisticGroup] + allStories.filter { $0.isLocalOptimistic != true }
        uploadState = .uploading(progress: 0.08, coverImage: cover)

        Task {
            do {
                var wireItems: [CreateStoryItemWireDTO] = []
                let total = max(Double(slides.count), 1.0)

                for (idx, slide) in slides.enumerated() {
                    let overlaysData = (try? JSONEncoder().encode(slide.overlays)) ?? Data("[]".utf8)
                    let overlaysJson = String(data: overlaysData, encoding: .utf8) ?? "[]"

                    if slide.mode == .text {
                        wireItems.append(
                            CreateStoryItemWireDTO(
                                mediaKind: "TEXT",
                                mimeType: nil,
                                fileSizeBytes: 0,
                                naturalWidth: 1080,
                                naturalHeight: 1920,
                                durationMs: 5000,
                                trimStartMs: 0,
                                trimEndMs: 0,
                                originalStorageKey: nil,
                                textBody: slide.textBody,
                                textBgId: slide.textBgId,
                                textColorHex: slide.textColorHex,
                                textFontId: slide.textFontId,
                                overlaysJson: overlaysJson
                            )
                        )
                    } else {
                        let mediaKind = slide.mode == .videos ? "VIDEO" : "PHOTO"
                        let uploadData: Data
                        let mime: String
                        if mediaKind == "VIDEO", let videoURL = slide.videoURL {
                            uploadData = try Data(contentsOf: videoURL)
                            mime = slide.mimeType
                        } else if let img = slide.image, let jpeg = img.jpegData(compressionQuality: 0.86) {
                            uploadData = jpeg
                            mime = "image/jpeg"
                        } else {
                            continue
                        }
                        if Int64(uploadData.count) > StoryCatalog.maxVideoBytes {
                            uploadState = .failed(message: "Max 50 MB", coverImage: cover)
                            return
                        }

                        let presignURL = URL(string: "\(authClient.baseURLString)/v1/stories/uploads/presign")!
                        guard var presignReq = authClient.authorizedRequest(url: presignURL, method: "POST") else { return }
                        presignReq.setValue("application/json", forHTTPHeaderField: "Content-Type")
                        presignReq.httpBody = try JSONEncoder().encode(PresignRequestDTO(mediaKind: mediaKind, mimeType: mime, fileSizeBytes: Int64(uploadData.count)))
                        let (pData, pRes) = try await URLSession.shared.data(for: presignReq)
                        guard let pHttp = pRes as? HTTPURLResponse, pHttp.statusCode == 200 else {
                            throw URLError(.badServerResponse)
                        }
                        let presign = try JSONDecoder().decode(PresignResponseDTO.self, from: pData)

                        var putReq = URLRequest(url: URL(string: presign.uploadUrl)!)
                        putReq.httpMethod = "PUT"
                        putReq.setValue(mime, forHTTPHeaderField: "Content-Type")
                        let (_, putRes) = try await URLSession.shared.upload(for: putReq, from: uploadData)
                        guard let putHttp = putRes as? HTTPURLResponse, (200...299).contains(putHttp.statusCode) else {
                            throw URLError(.cannotLoadFromNetwork)
                        }

                        wireItems.append(
                            CreateStoryItemWireDTO(
                                mediaKind: mediaKind,
                                mimeType: mime,
                                fileSizeBytes: Int64(uploadData.count),
                                naturalWidth: slide.naturalWidth,
                                naturalHeight: slide.naturalHeight,
                                durationMs: slide.durationMs,
                                trimStartMs: slide.trimStartMs,
                                trimEndMs: slide.trimEndMs,
                                originalStorageKey: presign.storageKey,
                                textBody: nil,
                                textBgId: nil,
                                textColorHex: nil,
                                textFontId: nil,
                                overlaysJson: overlaysJson
                            )
                        )
                    }
                    uploadState = .uploading(progress: min(0.88, Double(idx + 1) / total * 0.88), coverImage: cover)
                }

                uploadState = .processing(coverImage: cover)
                let createURL = URL(string: "\(authClient.baseURLString)/v1/stories")!
                guard var createReq = authClient.authorizedRequest(url: createURL, method: "POST") else { return }
                createReq.setValue("application/json", forHTTPHeaderField: "Content-Type")
                let body = CreateStoryWireDTO(
                    visibility: visibility.rawValue,
                    expiresHours: expiresHours,
                    aiLabeledByOwner: aiLabeled,
                    locationLabel: locationLabel?.isEmpty == true ? nil : locationLabel,
                    linkUrl: (linkUrl.map(StoryCatalog.isValidHttpsLink) == true) ? linkUrl : nil,
                    linkLabel: linkLabel?.isEmpty == true ? nil : linkLabel,
                    musicTrackId: musicTrack?.trackId,
                    musicTitle: musicTrack?.title,
                    musicArtist: musicTrack?.artist,
                    musicPreviewUrl: musicTrack?.previewUrl,
                    musicArtworkUrl: musicTrack?.artworkUrl,
                    customAudienceIds: customAudienceIds,
                    items: wireItems
                )
                createReq.httpBody = try JSONEncoder().encode(body)
                let (_, cRes) = try await URLSession.shared.data(for: createReq)
                guard let cHttp = cRes as? HTTPURLResponse, (200...299).contains(cHttp.statusCode) else {
                    throw URLError(.badServerResponse)
                }
                uploadState = .uploaded
                await refreshFeed(authClient: authClient)
            } catch {
                uploadState = .failed(message: "Upload failed", coverImage: cover)
            }
        }
    }

    func markViewed(authClient: TelefamAuthClient, itemId: String) async {
        guard !itemId.hasPrefix("local_") else { return }
        for gIdx in allStories.indices {
            if let iIdx = allStories[gIdx].items.firstIndex(where: { $0.id == itemId }) {
                allStories[gIdx].items[iIdx].isViewed = true
                let nextUnseen = allStories[gIdx].items.firstIndex(where: { !$0.isViewed })
                allStories[gIdx].allViewed = (nextUnseen == nil)
                allStories[gIdx].firstUnseenIndex = nextUnseen ?? 0
            }
        }
        let persisted = allStories.filter { $0.isLocalOptimistic != true }
        if let encoded = try? JSONEncoder().encode(StoryFeedResponseDTO(items: persisted)) {
            UserDefaults.standard.set(encoded, forKey: cacheKey)
        }
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/items/\(itemId)/view"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        _ = try? await URLSession.shared.data(for: req)
    }

    func submitAppeal(authClient: TelefamAuthClient, storyId: String, note: String) async -> Result<String, Error> {
        let trimmed = String(note.trimmingCharacters(in: .whitespacesAndNewlines).prefix(500))
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/\(storyId)/appeal"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else {
            return .failure(URLError(.badURL))
        }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        do {
            req.httpBody = try JSONEncoder().encode(StoryAppealRequestDTO(note: trimmed))
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                return .failure(URLError(.badServerResponse))
            }
            let decoded = try JSONDecoder().decode(StoryAppealResponseDTO.self, from: data)
            if let idx = allStories.firstIndex(where: { $0.storyId == storyId }) {
                allStories[idx].appealStatus = decoded.status
            }
            return .success(decoded.status)
        } catch {
            return .failure(error)
        }
    }

    func toggleLike(authClient: TelefamAuthClient, itemId: String) async -> Bool? {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/items/\(itemId)/like"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return nil }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return nil }
            let dto = try JSONDecoder().decode(StoryLikeToggleDTO.self, from: data)
            for gIdx in allStories.indices {
                if let iIdx = allStories[gIdx].items.firstIndex(where: { $0.id == itemId }) {
                    allStories[gIdx].items[iIdx].isLiked = dto.liked
                    allStories[gIdx].items[iIdx].likesCount = dto.likesCount
                }
            }
            return dto.liked
        } catch {
            return nil
        }
    }

    func listViewers(authClient: TelefamAuthClient, itemId: String) async -> [StoryAudienceMemberDTO] {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/items/\(itemId)/viewers"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        guard let (data, res) = try? await URLSession.shared.data(for: req),
              (res as? HTTPURLResponse)?.statusCode == 200,
              let decoded = try? JSONDecoder().decode(StoryAudienceListResponseDTO.self, from: data) else { return [] }
        return decoded.items
    }

    func listLikers(authClient: TelefamAuthClient, itemId: String) async -> [StoryAudienceMemberDTO] {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/items/\(itemId)/likes"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        guard let (data, res) = try? await URLSession.shared.data(for: req),
              (res as? HTTPURLResponse)?.statusCode == 200,
              let decoded = try? JSONDecoder().decode(StoryAudienceListResponseDTO.self, from: data) else { return [] }
        return decoded.items
    }

    func updatePrivacy(authClient: TelefamAuthClient, storyId: String, visibility: StoryVisibility, customIds: [String]) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/\(storyId)/privacy"),
              var req = authClient.authorizedRequest(url: url, method: "PATCH") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        struct Payload: Codable { let visibility: String; let customAudienceIds: [String] }
        req.httpBody = try? JSONEncoder().encode(Payload(visibility: visibility.rawValue, customAudienceIds: customIds))
        _ = try? await URLSession.shared.data(for: req)
        if let idx = allStories.firstIndex(where: { $0.storyId == storyId }) {
            allStories[idx].visibility = visibility.rawValue
            allStories[idx].customAudienceIds = customIds
        }
    }

    func deleteStory(authClient: TelefamAuthClient, storyId: String) async {
        if storyId.hasPrefix("local_") {
            allStories.removeAll(where: { $0.storyId == storyId })
            uploadState = .idle
            return
        }
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/\(storyId)"),
              let req = authClient.authorizedRequest(url: url, method: "DELETE") else { return }
        _ = try? await URLSession.shared.data(for: req)
        allStories.removeAll(where: { $0.storyId == storyId })
    }

    func muteUser(authClient: TelefamAuthClient, targetUserId: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/users/\(targetUserId)/mute"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = Data(#"{"muted":true}"#.utf8)
        _ = try? await URLSession.shared.data(for: req)
        allStories.removeAll(where: { $0.ownerId == targetUserId })
    }

    func reportItem(authClient: TelefamAuthClient, itemId: String, reason: String = "OTHER") async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/stories/items/\(itemId)/report"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = Data("{\"reason\":\"\(reason)\",\"details\":\"\"}".utf8)
        _ = try? await URLSession.shared.data(for: req)
    }

    func decodeOverlays(_ raw: String) -> [StoryOverlayDTO] {
        guard let data = raw.data(using: .utf8),
              let arr = try? JSONDecoder().decode([StoryOverlayDTO].self, from: data) else { return [] }
        return arr
    }

    func wipeForLogout() {
        allStories = []
        mutualFriends = []
        uploadState = .idle
        UserDefaults.standard.removeObject(forKey: cacheKey)
        UserDefaults.standard.removeObject(forKey: etagKey)
        StoryMediaCache.shared.clearAll()
    }
}
