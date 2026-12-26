import Foundation
import CryptoKit
import SwiftUI
import UIKit
import UserNotifications

enum PostVisibilityIOS: String, CaseIterable, Identifiable {
    case pub = "PUBLIC"
    case friends = "FRIENDS"
    case priv = "PRIVATE"
    case subscribers = "SUBSCRIBERS"

    var id: String { rawValue }
    var label: String {
        switch self {
        case .pub: return "Public"
        case .friends: return "Friends"
        case .priv: return "Private"
        case .subscribers: return "Subscribers"
        }
    }
    var iconName: String {
        switch self {
        case .pub: return "globe"
        case .friends: return "person.2"
        case .priv: return "lock"
        case .subscribers: return "crown.fill"
        }
    }
}

enum CommentAudienceIOS: String, CaseIterable, Identifiable {
    case everyone = "EVERYONE"
    case friends = "FRIENDS"
    case subscribers = "SUBSCRIBERS"
    case none = "NONE"

    var id: String { rawValue }
    var label: String {
        switch self {
        case .everyone: return "Everyone"
        case .friends: return "Friends"
        case .subscribers: return "Subscribers"
        case .none: return "No one"
        }
    }
}

struct PostBackgroundSpecIOS: Identifiable {
    let id: String
    let label: String
    let colors: [Color]
    let textColor: Color
    let isNone: Bool

    static let all: [PostBackgroundSpecIOS] = [
        PostBackgroundSpecIOS(id: "none", label: "None", colors: [], textColor: .primary, isNone: true),
        PostBackgroundSpecIOS(id: "crimson_glow", label: "Crimson", colors: [Color(red: 0.29, green: 0.03, blue: 0.06), Color(red: 0.55, green: 0.05, blue: 0.12), Color(red: 0.11, green: 0.02, blue: 0.03)], textColor: .white, isNone: false),
        PostBackgroundSpecIOS(id: "aurora_blue", label: "Aurora", colors: [Color(red: 0.09, green: 0.15, blue: 0.66), Color(red: 0.50, green: 0.26, blue: 1.0), Color(red: 0.16, green: 0.56, blue: 1.0)], textColor: .white, isNone: false),
        PostBackgroundSpecIOS(id: "sunset_bay", label: "Sunset", colors: [Color(red: 0.16, green: 0.42, blue: 0.66), Color(red: 0.92, green: 0.54, blue: 0.24), Color(red: 0.96, green: 0.76, blue: 0.27)], textColor: .white, isNone: false),
        PostBackgroundSpecIOS(id: "obsidian_stripe", label: "Obsidian", colors: [Color(red: 0.06, green: 0.06, blue: 0.08), Color(red: 0.17, green: 0.17, blue: 0.20), Color(red: 0.04, green: 0.04, blue: 0.05)], textColor: .white, isNone: false),
        PostBackgroundSpecIOS(id: "frost_silver", label: "Silver", colors: [Color(red: 0.91, green: 0.93, blue: 0.95), Color(red: 0.82, green: 0.85, blue: 0.89), Color(red: 0.97, green: 0.98, blue: 0.99)], textColor: Color(red: 0.07, green: 0.07, blue: 0.09), isNone: false)
    ]
}

struct PostFontSpecIOS: Identifiable {
    let id: String
    let label: String
    let design: Font.Design
    let weight: Font.Weight
    let italic: Bool

    static let all: [PostFontSpecIOS] = [
        PostFontSpecIOS(id: "inter", label: "Inter", design: .default, weight: .semibold, italic: false),
        PostFontSpecIOS(id: "space_grotesk", label: "Grotesk", design: .rounded, weight: .bold, italic: false),
        PostFontSpecIOS(id: "playfair_display", label: "Serif", design: .serif, weight: .semibold, italic: false),
        PostFontSpecIOS(id: "montserrat", label: "Bold", design: .default, weight: .black, italic: false),
        PostFontSpecIOS(id: "pacifico", label: "Script", design: .serif, weight: .medium, italic: true)
    ]
}

struct PostAudioTrackIOS: Codable, Identifiable {
    let trackId: String
    let title: String
    let artist: String
    let previewUrl: String
    let artworkUrl: String?
    let durationMs: Int64
    let source: String
    let isOriginalSound: Bool?
    var id: String { "\(source):\(trackId)" }
}

struct PostMentionCandidateIOS: Codable, Identifiable {
    let userId: String
    let displayName: String
    let username: String
    let avatarUrl: String?
    let isVerified: Bool?
    var id: String { userId }
}

struct DuplicateMatchIOS: Codable {
    let matchId: String
    let originalPostId: String
    let originalOwnerUserId: String
    let originalOwnerDisplayName: String
    let originalOwnerUsername: String
    let originalOwnerAvatarUrl: String?
    let originalPreviewThumbUrl: String?
    let originalPreviewVideoUrl: String?
    let originalMediaKind: String
    let matchType: String
    let matchedFrames: Int
    let similarityRatio: Double
}

struct PostStatusResponseIOS: Codable {
    let postId: String
    let publishState: String
    let processingStage: String
    let processingProgress: Int
    let duplicateMatch: DuplicateMatchIOS?
}

struct PostUploadStateIOS {
    var postId: String? = nil
    var isActive: Bool = false
    var overallProgress: Double = 0.0
    var uploadDone: Bool = false
    var uploadSubtitle: String = "Preparing media..."
    var processingActive: Bool = false
    var processingDone: Bool = false
    var processingSubtitle: String = "Adding details..."
    var publishingActive: Bool = false
    var publishingDone: Bool = false
    var publishingSubtitle: String = "Almost done..."
    var chipLabel: String = "This may take a few seconds"
    var errorMessage: String? = nil
    var publishState: String? = nil
    var duplicateMatch: DuplicateMatchIOS? = nil
}

@MainActor
final class PostUploadServiceIOS: ObservableObject {
    static let maxUploadBytes: Int64 = 200 * 1024 * 1024
    static let chunkSizeBytes: Int = 4 * 1024 * 1024
    static let maxPhotos: Int = 20
    static let maxCaptionLength: Int = 5000
    static let maxBgCaptionLength: Int = 280

    @Published var state = PostUploadStateIOS()
    private let authClient: TelefamAuthClient
    private var bgTask: UIBackgroundTaskIdentifier = .invalid

    init(authClient: TelefamAuthClient) {
        self.authClient = authClient
    }

    func reset() {
        state = PostUploadStateIOS()
    }

    static func computeAutoTrimEndMs(fileSizeBytes: Int64, durationMs: Int64) -> (Int64, Bool) {
        guard fileSizeBytes > maxUploadBytes, durationMs > 1_000 else { return (durationMs, false) }
        let ratio = max(0.05, min(0.98, Double(maxUploadBytes) * 0.96 / Double(fileSizeBytes)))
        return (max(1_000, Int64(Double(durationMs) * ratio)), true)
    }

    func searchAudio(query: String) async -> [PostAudioTrackIOS] {
        let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        guard let url = URL(string: "\(authClient.baseURLString)/v1/posts/audio/search?q=\(encoded)"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard (resp as? HTTPURLResponse)?.statusCode == 200 else { return [] }
            struct Wrap: Codable { let tracks: [PostAudioTrackIOS] }
            return (try? JSONDecoder().decode(Wrap.self, from: data))?.tracks ?? []
        } catch {
            return []
        }
    }

    func searchMentions(query: String) async -> [PostMentionCandidateIOS] {
        let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        guard let url = URL(string: "\(authClient.baseURLString)/v1/posts/mentions/search?q=\(encoded)"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard (resp as? HTTPURLResponse)?.statusCode == 200 else { return [] }
            struct Wrap: Codable { let users: [PostMentionCandidateIOS] }
            return (try? JSONDecoder().decode(Wrap.self, from: data))?.users ?? []
        } catch {
            return []
        }
    }

    func startPostUpload(
        caption: String,
        backgroundId: String?,
        fontId: String,
        visibility: PostVisibilityIOS,
        allowComments: Bool,
        commentAudience: CommentAudienceIOS,
        allowDownloads: Bool,
        aiLabeled: Bool,
        song: PostAudioTrackIOS?,
        photoDatas: [Data],
        videoURL: URL?,
        videoDurationMs: Int64,
        trimStartMs: Int64,
        trimEndMs: Int64,
        autoTrimmed: Bool,
        coverFrameMs: Int64,
        customThumbData: Data?
    ) {
        beginBgTask()
        state = PostUploadStateIOS(
            isActive: true,
            overallProgress: 0.05,
            uploadSubtitle: photoDatas.isEmpty && videoURL == nil ? "Starting..." : "Uploading media...",
            chipLabel: "This may take a few seconds"
        )

        Task {
            defer { endBgTask() }
            do {
                var mediaPayloads: [[String: Any]] = []

                if let videoURL = videoURL {
                    let videoData = try Data(contentsOf: videoURL, options: .mappedIfSafe)
                    let key = try await uploadChunked(data: videoData, mediaKind: "VIDEO", mimeType: "video/mp4") { frac in
                        self.state.overallProgress = min(0.72, frac * 0.72)
                        self.state.uploadSubtitle = "Uploading video \(Int(self.state.overallProgress * 100))%"
                    }
                    var thumbKey: String? = nil
                    if let thumbData = customThumbData {
                        thumbKey = try await uploadChunked(data: thumbData, mediaKind: "THUMBNAIL", mimeType: "image/jpeg") { _ in }
                    }
                    var item: [String: Any] = [
                        "mediaKind": "VIDEO",
                        "mimeType": "video/mp4",
                        "fileSizeBytes": videoData.count,
                        "durationMs": videoDurationMs,
                        "trimStartMs": trimStartMs,
                        "trimEndMs": trimEndMs,
                        "autoTrimmed": autoTrimmed,
                        "originalStorageKey": key,
                        "coverFrameMs": coverFrameMs
                    ]
                    if let tk = thumbKey { item["manualThumbnailKey"] = tk }
                    mediaPayloads.append(item)
                } else {
                    for (idx, data) in photoDatas.enumerated() {
                        let key = try await uploadChunked(data: data, mediaKind: "PHOTO", mimeType: "image/jpeg") { frac in
                            let done = (Double(idx) + frac) / Double(max(1, photoDatas.count))
                            self.state.overallProgress = min(0.72, done * 0.72)
                            self.state.uploadSubtitle = "Photo \(idx + 1) of \(photoDatas.count)"
                        }
                        mediaPayloads.append([
                            "mediaKind": "PHOTO",
                            "mimeType": "image/jpeg",
                            "fileSizeBytes": data.count,
                            "originalStorageKey": key
                        ])
                    }
                }

                let readyLabel = videoURL != nil ? "Video ready" : (photoDatas.isEmpty ? "Ready" : (photoDatas.count == 1 ? "Photo ready" : "\(photoDatas.count) photos ready"))
                state.uploadDone = true
                state.uploadSubtitle = readyLabel
                state.processingActive = true
                state.processingSubtitle = "Adding details..."
                state.overallProgress = 0.76

                var body: [String: Any] = [
                    "caption": caption,
                    "fontId": fontId,
                    "visibility": visibility.rawValue,
                    "allowComments": allowComments,
                    "commentAudience": allowComments ? commentAudience.rawValue : "NONE",
                    "allowDownloads": allowDownloads,
                    "aiLabeledByOwner": aiLabeled,
                    "media": mediaPayloads
                ]
                if let bg = backgroundId { body["backgroundId"] = bg }
                if let s = song {
                    body["musicTrackId"] = s.trackId
                    body["musicTitle"] = s.title
                    body["musicArtist"] = s.artist
                    body["musicPreviewUrl"] = s.previewUrl
                    body["musicSource"] = s.source
                    if let art = s.artworkUrl { body["musicArtworkUrl"] = art }
                }

                guard let createUrl = URL(string: "\(authClient.baseURLString)/v1/posts"),
                      var req = authClient.authorizedRequest(url: createUrl, method: "POST") else {
                    throw URLError(.badURL)
                }
                req.setValue("application/json", forHTTPHeaderField: "Content-Type")
                req.httpBody = try JSONSerialization.data(withJSONObject: body)

                let (createData, createResp) = try await URLSession.shared.data(for: req)
                guard let http = createResp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                    throw URLError(.badServerResponse)
                }
                let created = try JSONDecoder().decode(PostStatusResponseIOS.self, from: createData)
                state.postId = created.postId

                // Poll processing status until published or duplicate match found.
                for _ in 0..<45 {
                    try? await Task.sleep(nanoseconds: 1_500_000_000)
                    guard let statusUrl = URL(string: "\(authClient.baseURLString)/v1/posts/\(created.postId)/status"),
                          let sReq = authClient.authorizedRequest(url: statusUrl, method: "GET") else { break }
                    guard let (sData, sResp) = try? await URLSession.shared.data(for: sReq),
                          (sResp as? HTTPURLResponse)?.statusCode == 200,
                          let status = try? JSONDecoder().decode(PostStatusResponseIOS.self, from: sData) else { continue }

                    state.overallProgress = min(0.99, 0.74 + (Double(status.processingProgress) / 100.0) * 0.25)
                    if status.publishState == "DUPLICATE_REVIEW", let dup = status.duplicateMatch {
                        state.isActive = false
                        state.processingDone = true
                        state.processingSubtitle = "Content matched"
                        state.publishingActive = true
                        state.publishingSubtitle = "Action required"
                        state.publishState = "DUPLICATE_REVIEW"
                        state.duplicateMatch = dup
                        postLocalNotification(title: "Review match", body: "Similar content found")
                        return
                    }
                    if status.publishState == "PUBLISHED" {
                        break
                    }
                    if status.processingStage == "PUBLISHING" {
                        state.processingDone = true
                        state.processingSubtitle = "Ready"
                        state.publishingActive = true
                    }
                }

                state.isActive = false
                state.overallProgress = 1.0
                state.processingDone = true
                state.processingSubtitle = "Done"
                state.publishingDone = true
                state.publishingSubtitle = "Posted"
                state.chipLabel = "Posted"
                state.publishState = "PUBLISHED"
                postLocalNotification(title: "Posted", body: "Your post is live on Telefam")
            } catch {
                state.isActive = false
                state.errorMessage = error.localizedDescription
                state.chipLabel = "Upload paused"
            }
        }
    }

    func resolveDuplicate(postId: String, action: String, appealReason: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/posts/\(postId)/duplicate/resolve"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["action": action, "appealReason": appealReason])
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           (resp as? HTTPURLResponse)?.statusCode == 200,
           let status = try? JSONDecoder().decode(PostStatusResponseIOS.self, from: data) {
            if status.publishState == "REMOVED" {
                reset()
            } else {
                state.isActive = false
                state.overallProgress = 1.0
                state.uploadDone = true
                state.processingDone = true
                state.publishingDone = true
                state.publishingSubtitle = "Posted"
                state.chipLabel = "Posted"
                state.publishState = "PUBLISHED"
                state.duplicateMatch = nil
            }
        }
    }

    private func uploadChunked(data: Data, mediaKind: String, mimeType: String, onProgress: (Double) -> Void) async throws -> String {
        guard let initUrl = URL(string: "\(authClient.baseURLString)/v1/posts/uploads/init"),
              var initReq = authClient.authorizedRequest(url: initUrl, method: "POST") else {
            throw URLError(.badURL)
        }
        initReq.setValue("application/json", forHTTPHeaderField: "Content-Type")
        initReq.httpBody = try JSONSerialization.data(withJSONObject: [
            "mediaKind": mediaKind,
            "mimeType": mimeType,
            "totalSizeBytes": data.count,
            "chunkSizeBytes": Self.chunkSizeBytes
        ])
        let (initData, initResp) = try await URLSession.shared.data(for: initReq)
        guard let http = initResp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        struct InitResp: Codable { let uploadId: String; let chunkSizeBytes: Int; let totalChunks: Int }
        let session = try JSONDecoder().decode(InitResp.self, from: initData)

        for idx in 0..<session.totalChunks {
            let start = idx * session.chunkSizeBytes
            let end = min(data.count, start + session.chunkSizeBytes)
            let slice = data.subdata(in: start..<end)
            let sha = SHA256.hash(data: slice).map { String(format: "%02x", $0) }.joined()
            guard let chunkUrl = URL(string: "\(authClient.baseURLString)/v1/posts/uploads/\(session.uploadId)/chunks/\(idx)"),
                  var cReq = authClient.authorizedRequest(url: chunkUrl, method: "PUT") else {
                throw URLError(.badURL)
            }
            cReq.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
            cReq.setValue(sha, forHTTPHeaderField: "X-Chunk-Sha256")
            let (_, cResp) = try await URLSession.shared.upload(for: cReq, from: slice)
            guard let ch = cResp as? HTTPURLResponse, (200...299).contains(ch.statusCode) else {
                throw URLError(.cannotLoadFromNetwork)
            }
            onProgress(Double(end) / Double(max(1, data.count)))
        }

        guard let doneUrl = URL(string: "\(authClient.baseURLString)/v1/posts/uploads/\(session.uploadId)/complete"),
              let doneReq = authClient.authorizedRequest(url: doneUrl, method: "POST") else {
            throw URLError(.badURL)
        }
        let (doneData, doneResp) = try await URLSession.shared.data(for: doneReq)
        guard let dh = doneResp as? HTTPURLResponse, (200...299).contains(dh.statusCode) else {
            throw URLError(.badServerResponse)
        }
        struct DoneResp: Codable { let storageKey: String }
        return try JSONDecoder().decode(DoneResp.self, from: doneData).storageKey
    }

    private func beginBgTask() {
        endBgTask()
        bgTask = UIApplication.shared.beginBackgroundTask(withName: "TelefamPostUpload") { [weak self] in
            self?.endBgTask()
        }
    }

    private func endBgTask() {
        if bgTask != .invalid {
            UIApplication.shared.endBackgroundTask(bgTask)
            bgTask = .invalid
        }
    }

    private func postLocalNotification(title: String, body: String) {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        let req = UNNotificationRequest(identifier: "telefam_post_upload_\(UUID().uuidString)", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }
}
