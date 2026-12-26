import AVFoundation
import Foundation
import Photos
import SwiftUI

struct InterestOptionIOS: Codable, Identifiable {
    let slug: String
    let label: String
    var id: String { slug }
}

struct UserInterestsResponseIOS: Codable {
    let completedOnboarding: Bool
    let selectedSlugs: [String]
    let options: [InterestOptionIOS]
    let minRequired: Int
}

struct ReelItemIOS: Codable, Identifiable {
    let postId: String
    let ownerUserId: String
    let ownerDisplayName: String
    let ownerUsername: String
    let ownerAvatarUrl: String?
    let ownerIsVerified: Bool
    var isFollowingCreator: Bool
    let hasActivePublicStory: Bool
    let hasUnseenPublicStory: Bool
    var caption: String
    var visibility: String
    var allowComments: Bool
    var allowDownloads: Bool
    let musicTitle: String?
    let musicArtist: String?
    let mediaUrl: String?
    let hlsUrl: String?
    let thumbnailUrl: String?
    let width: Int
    let height: Int
    let durationMs: Int64
    var likesCount: Int64
    var commentsCount: Int64
    var sharesCount: Int64
    var savesCount: Int64
    var viewsCount: Int64
    var isLiked: Bool
    var isSaved: Bool
    var isPinnedOnProfile: Bool
    let topics: [String]
    let attributedOwnerUsername: String?
    let shareUrl: String
    var id: String { postId }

    var bestPlayUrl: URL? {
        if let h = hlsUrl, let u = URL(string: h) { return u }
        if let m = mediaUrl, let u = URL(string: m) { return u }
        return nil
    }
    var isLandscape: Bool { width > 0 && height > 0 && Double(width) > Double(height) * 1.15 }
}

struct ReelsFeedResponseIOS: Codable {
    let items: [ReelItemIOS]
    let mode: String
    let hasMore: Bool
}

struct ReelSearchSuggestionIOS: Codable, Identifiable {
    let text: String
    let kind: String
    let subtitle: String
    let targetUserId: String?
    let avatarUrl: String?
    let isVerified: Bool
    var id: String { "\(kind):\(text):\(targetUserId ?? "")" }
}

struct ProfileVideoTileIOS: Codable, Identifiable {
    let postId: String
    let ownerUserId: String
    let thumbnailUrl: String?
    let viewsCount: Int64
    let isPinnedOnProfile: Bool
    var id: String { postId }
}

struct ReelsWsDeltaIOS: Codable {
    let type: String
    let postId: String?
    let targetUserId: String?
    let likesCount: Int64?
    let savesCount: Int64?
    let sharesCount: Int64?
    let viewsCount: Int64?
    let isFollowing: Bool?
    let isPinned: Bool?
    let totalCommentsCount: Int64?
}

@MainActor
final class ReelsStoreIOS: ObservableObject {
    @Published var reels: [ReelItemIOS] = []
    @Published var activeMode: String = "FOR_YOU"
    @Published var needsInterests: Bool = false
    @Published var interestOptions: [InterestOptionIOS] = []
    @Published var selectedInterests: Set<String> = []
    @Published var isLoading: Bool = false
    @Published var toastMessage: String? = nil

    private let authClient: TelefamAuthClient
    var client: TelefamAuthClient { authClient }
    private var wsTask: URLSessionWebSocketTask?
    private var wsActive = false
    private var preloadedIds: Set<String> = []
    private let cacheDir: URL

    init(authClient: TelefamAuthClient) {
        self.authClient = authClient
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first!
        self.cacheDir = base.appendingPathComponent("TelefamReelsCache", isDirectory: true)
        try? FileManager.default.createDirectory(at: cacheDir, withIntermediateDirectories: true)
    }

    static func formatCompactCount(_ count: Int64) -> String {
        let safe = max(0, count)
        if safe >= 1_000_000 { return String(format: "%.1fM", Double(safe) / 1_000_000.0).replacingOccurrences(of: ".0M", with: "M") }
        if safe >= 1_000 { return String(format: "%.1fK", Double(safe) / 1_000.0).replacingOccurrences(of: ".0K", with: "K") }
        return "\(safe)"
    }

    static func adaptiveCacheBudgetBytes() -> Int64 {
        let minBytes: Int64 = 100 * 1024 * 1024
        let maxBytes: Int64 = 250 * 1024 * 1024
        guard let url = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first,
              let vals = try? url.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]),
              let free = vals.volumeAvailableCapacityForImportantUsage else { return minBytes }
        let fivePct = Int64(Double(free) * 0.05)
        return max(minBytes, min(maxBytes, fivePct))
    }

    func loadInterestsIfNeeded(startPostId: String? = nil) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/interests"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           (resp as? HTTPURLResponse)?.statusCode == 200,
           let body = try? JSONDecoder().decode(UserInterestsResponseIOS.self, from: data) {
            interestOptions = body.options
            selectedInterests = Set(body.selectedSlugs)
            if startPostId == nil && !body.completedOnboarding {
                needsInterests = true
            }
        }
    }

    func saveInterests(_ slugs: [String]) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/interests"),
              var req = authClient.authorizedRequest(url: url, method: "PUT") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["slugs": slugs])
        _ = try? await URLSession.shared.data(for: req)
        selectedInterests = Set(slugs)
        needsInterests = false
        await loadFeed(mode: "FOR_YOU")
    }

    func loadFeed(mode: String? = nil, startPostId: String? = nil) async {
        let targetMode = mode ?? activeMode
        activeMode = targetMode
        isLoading = true
        defer { isLoading = false }
        var urlStr = "\(authClient.baseURLString)/v1/reels/feed?mode=\(targetMode)&limit=15"
        if let s = startPostId, !s.isEmpty { urlStr += "&startPostId=\(s)" }
        guard let url = URL(string: urlStr),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           (resp as? HTTPURLResponse)?.statusCode == 200,
           let body = try? JSONDecoder().decode(ReelsFeedResponseIOS.self, from: data) {
            reels = body.items
            preloadUpcoming(from: -1)
        }
    }

    func preloadUpcoming(from currentIndex: Int) {
        let start = max(0, currentIndex + 1)
        let end = min(reels.count - 1, currentIndex + 5)
        guard start <= end else { return }
        let budget = Self.adaptiveCacheBudgetBytes()
        for idx in start...end {
            let item = reels[idx]
            guard !preloadedIds.contains(item.postId), let rawUrl = item.mediaUrl, let url = URL(string: rawUrl) else { continue }
            preloadedIds.insert(item.postId)
            let dest = cacheDir.appendingPathComponent("\(item.postId).chunk")
            Task.detached(priority: .utility) {
                var r = URLRequest(url: url)
                r.setValue("bytes=0-1572863", forHTTPHeaderField: "Range")
                if let (data, _) = try? await URLSession.shared.data(for: r) {
                    try? data.write(to: dest, options: .atomic)
                }
                self.trimCacheIfNeeded(maxBytes: budget)
            }
        }
    }

    nonisolated private func trimCacheIfNeeded(maxBytes: Int64) {
        let fm = FileManager.default
        guard let files = try? fm.contentsOfDirectory(at: cacheDir, includingPropertiesForKeys: [.fileSizeKey, .contentModificationDateKey]) else { return }
        var total: Int64 = 0
        var entries: [(URL, Int64, Date)] = []
        for f in files {
            let vals = try? f.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
            let sz = Int64(vals?.fileSize ?? 0)
            let dt = vals?.contentModificationDate ?? .distantPast
            total += sz
            entries.append((f, sz, dt))
        }
        guard total > maxBytes else { return }
        for (url, sz, _) in entries.sorted(by: { $0.2 < $1.2 }) {
            try? fm.removeItem(at: url)
            total -= sz
            if total <= maxBytes { break }
        }
    }

    func startWebSocket() {
        guard !wsActive else { return }
        wsActive = true
        connectWs()
    }

    func stopWebSocket() {
        wsActive = false
        wsTask?.cancel(with: .goingAway, reason: nil)
        wsTask = nil
    }

    private func connectWs() {
        guard wsActive else { return }
        let base = authClient.baseURLString
        let wsStr = base.replacingOccurrences(of: "https://", with: "wss://").replacingOccurrences(of: "http://", with: "ws://") + "/v1/reels/ws"
        guard let url = URL(string: wsStr),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        let task = URLSession.shared.webSocketTask(with: req)
        wsTask = task
        task.resume()
        receiveNext(task)
    }

    private func receiveNext(_ task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            Task { @MainActor in
                guard let self else { return }
                switch result {
                case .success(let msg):
                    if case .string(let text) = msg, let data = text.data(using: .utf8),
                       let delta = try? JSONDecoder().decode(ReelsWsDeltaIOS.self, from: data) {
                        self.applyDelta(delta)
                    }
                    self.receiveNext(task)
                case .failure:
                    if self.wsActive {
                        try? await Task.sleep(nanoseconds: 3_000_000_000)
                        self.connectWs()
                    }
                }
            }
        }
    }

    private func applyDelta(_ d: ReelsWsDeltaIOS) {
        switch d.type {
        case "STATS_UPDATE":
            guard let pid = d.postId, let idx = reels.firstIndex(where: { $0.postId == pid }) else { return }
            if let v = d.likesCount { reels[idx].likesCount = v }
            if let v = d.savesCount { reels[idx].savesCount = v }
            if let v = d.sharesCount { reels[idx].sharesCount = v }
            if let v = d.viewsCount { reels[idx].viewsCount = v }
        case "FOLLOW_UPDATE":
            guard let tid = d.targetUserId, let f = d.isFollowing else { return }
            for i in reels.indices where reels[i].ownerUserId == tid { reels[i].isFollowingCreator = f }
        case "DELETED":
            if let pid = d.postId { reels.removeAll { $0.postId == pid } }
        case "POST_COMMENTS_COUNT_UPDATED":
            if let pid = d.postId, let cnt = d.totalCommentsCount,
               let idx = reels.firstIndex(where: { $0.postId == pid }) {
                reels[idx].commentsCount = cnt
            }
        case "CACHE_HINT":
            preloadUpcoming(from: -1)
        default: break
        }
    }

    func toggleLike(_ postId: String) async {
        guard let idx = reels.firstIndex(where: { $0.postId == postId }) else { return }
        reels[idx].isLiked.toggle()
        reels[idx].likesCount = max(0, reels[idx].likesCount + (reels[idx].isLiked ? 1 : -1))
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(postId)/like"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Resp: Codable { let isLiked: Bool; let likesCount: Int64 }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Resp.self, from: data),
           let i2 = reels.firstIndex(where: { $0.postId == postId }) {
            reels[i2].isLiked = body.isLiked
            reels[i2].likesCount = body.likesCount
        }
    }

    func toggleSave(_ postId: String) async {
        guard let idx = reels.firstIndex(where: { $0.postId == postId }) else { return }
        reels[idx].isSaved.toggle()
        reels[idx].savesCount = max(0, reels[idx].savesCount + (reels[idx].isSaved ? 1 : -1))
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(postId)/save"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Resp: Codable { let isSaved: Bool; let savesCount: Int64 }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Resp.self, from: data),
           let i2 = reels.firstIndex(where: { $0.postId == postId }) {
            reels[i2].isSaved = body.isSaved
            reels[i2].savesCount = body.savesCount
        }
    }

    func toggleFollow(_ targetUserId: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/users/\(targetUserId)/follow"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Resp: Codable { let isFollowing: Bool }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Resp.self, from: data) {
            for i in reels.indices where reels[i].ownerUserId == targetUserId { reels[i].isFollowingCreator = body.isFollowing }
        }
    }

    func recordShare(_ postId: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(postId)/share"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["channel": "SYSTEM"])
        _ = try? await URLSession.shared.data(for: req)
    }

    func startWatchSession(_ postId: String) async -> (String, String)? {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(postId)/watch/start"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return nil }
        struct Resp: Codable { let sessionId: String; let sessionToken: String }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let b = try? JSONDecoder().decode(Resp.self, from: data) {
            return (b.sessionId, b.sessionToken)
        }
        return nil
    }

    func sendHeartbeat(sessionId: String, token: String, deltaMs: Int64, rate: Double, completed: Bool, replayed: Bool) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/watch/\(sessionId)/heartbeat"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: [
            "sessionToken": token,
            "reportedWatchDeltaMs": deltaMs,
            "playbackRate": rate,
            "completed": completed,
            "replayed": replayed
        ])
        _ = try? await URLSession.shared.data(for: req)
    }

    func searchSuggestions(query: String) async -> [ReelSearchSuggestionIOS] {
        let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/search/suggestions?q=\(enc)"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        struct Wrap: Codable { let suggestions: [ReelSearchSuggestionIOS] }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Wrap.self, from: data) { return body.suggestions }
        return []
    }

    func searchReels(query: String) async -> [ReelItemIOS] {
        let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/search?q=\(enc)&limit=24"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(ReelsFeedResponseIOS.self, from: data) { return body.items }
        return []
    }

    func fetchUserVideos(userId: String, saved: Bool = false) async -> [ProfileVideoTileIOS] {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/users/\(userId)/videos?saved=\(saved)"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return [] }
        struct Wrap: Codable { let items: [ProfileVideoTileIOS] }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Wrap.self, from: data) { return body.items }
        return []
    }

    func sendSimpleAction(path: String, method: String, body: [String: Any]? = nil) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(path)"),
              var req = authClient.authorizedRequest(url: url, method: method) else { return }
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        }
        _ = try? await URLSession.shared.data(for: req)
    }

    func downloadToPhotos(_ postId: String) async -> Bool {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/\(postId)/download"),
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return false }
        struct Resp: Codable { let downloadUrl: String }
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let dl = try? JSONDecoder().decode(Resp.self, from: data),
              let mediaUrl = URL(string: dl.downloadUrl),
              let (tmp, _) = try? await URLSession.shared.download(from: mediaUrl) else { return false }
        let dest = FileManager.default.temporaryDirectory.appendingPathComponent("telefam_\(postId).mp4")
        try? FileManager.default.removeItem(at: dest)
        try? FileManager.default.moveItem(at: tmp, to: dest)
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else { return false }
        return await withCheckedContinuation { cont in
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: dest)
            }) { ok, _ in cont.resume(returning: ok) }
        }
    }
}
