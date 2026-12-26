import Combine
import Foundation
import SwiftUI

struct CommentItemIOS: Identifiable, Codable, Equatable {
    let id: String
    let postId: String
    let authorUserId: String
    let authorDisplayName: String
    let authorUsername: String
    let authorAvatarUrl: String?
    let authorIsVerified: Bool
    var isFollowingAuthor: Bool
    let isPostOwner: Bool
    let isCommentOwner: Bool
    let parentCommentId: String?
    let rootCommentId: String?
    let depth: Int
    var body: String
    let mediaKind: String?
    let mediaUrl: String?
    let mediaPreviewUrl: String?
    let mediaWidth: Int?
    let mediaHeight: Int?
    var isPinned: Bool
    var likesCount: Int64
    var repliesCount: Int64
    var isLiked: Bool
    var isEdited: Bool
    let createdAtEpochMs: Int64
    var previewReplies: [CommentItemIOS]?
    var hasMoreReplies: Bool?
    var remainingRepliesCount: Int64?
}

struct CommentsPageIOS: Codable {
    let postId: String
    let postOwnerUserId: String
    let allowComments: Bool
    let totalCommentsCount: Int64
    let sortMode: String
    let items: [CommentItemIOS]
    let nextCursor: String?
    let hasMore: Bool
}

struct RepliesPageIOS: Codable {
    let rootCommentId: String
    let items: [CommentItemIOS]
    let nextCursor: String?
    let hasMore: Bool
}

struct PinConflictIOS: Codable {
    let existingCommentId: String
    let existingAuthorUsername: String
    let existingSnippet: String
}

struct KlipdropStickerItemIOS: Identifiable, Codable, Equatable {
    let id: String
    let category: String
    let title: String
    let previewUrl: String
    let fullUrl: String
}

enum CommentSendStatusIOS: Equatable {
    case sending
    case sent
    case failed
}

struct CommentUIRowIOS: Identifiable, Equatable {
    var dto: CommentItemIOS
    var sendStatus: CommentSendStatusIOS = .sent
    var localImageData: Data? = nil
    var clientMutationId: String? = nil
    var id: String { dto.id }
}

@MainActor
final class CommentsStoreIOS: ObservableObject {
    @Published var items: [CommentUIRowIOS] = []
    @Published var totalCommentsCount: Int64 = 0
    @Published var allowComments: Bool = true
    @Published var sortMode: String = "TOP"
    @Published var isLoading: Bool = true
    @Published var isLoadingMore: Bool = false
    @Published var loadError: String? = nil
    @Published var hasMore: Bool = false
    @Published var expandedReplies: [String: [CommentItemIOS]] = [:]
    @Published var expandedHasMore: [String: Bool] = [:]
    @Published var loadingReplyRoots: Set<String> = []
    @Published var pinConflict: (target: CommentItemIOS, conflict: PinConflictIOS)? = nil
    @Published var celebrationTrigger: Int = 0
    @Published var celebrationBurst: Bool = false
    @Published var toast: String? = nil

    private var nextCursor: String? = nil
    private var expandedCursors: [String: String?] = [:]
    private let postId: String
    private let authClient: TelefamAuthClient
    private let onCountChanged: (Int64) -> Void
    private let onFollowChanged: (String, Bool) -> Void

    init(
        postId: String,
        initialCount: Int64,
        authClient: TelefamAuthClient,
        onCountChanged: @escaping (Int64) -> Void,
        onFollowChanged: @escaping (String, Bool) -> Void
    ) {
        self.postId = postId
        self.totalCommentsCount = initialCount
        self.authClient = authClient
        self.onCountChanged = onCountChanged
        self.onFollowChanged = onFollowChanged
    }

    func loadComments(reset: Bool, mode: String? = nil) async {
        let targetMode = mode ?? sortMode
        if reset {
            sortMode = targetMode
            isLoading = true
            loadError = nil
        } else {
            guard !isLoadingMore, hasMore else { return }
            isLoadingMore = true
        }
        var comps = URLComponents(string: "\(authClient.baseURLString)/v1/comments/posts/\(postId)")
        var qs = [URLQueryItem(name: "sort", value: targetMode), URLQueryItem(name: "limit", value: "20")]
        if !reset, let cur = nextCursor { qs.append(URLQueryItem(name: "cursor", value: cur)) }
        comps?.queryItems = qs

        guard let url = comps?.url,
              let req = authClient.authorizedRequest(url: url, method: "GET") else {
            if reset { loadError = "Comments unavailable" }
            isLoading = false
            isLoadingMore = false
            return
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                if reset { loadError = "Unable to load comments" }
                isLoading = false
                isLoadingMore = false
                return
            }
            let body = try JSONDecoder().decode(CommentsPageIOS.self, from: data)
            totalCommentsCount = body.totalCommentsCount
            onCountChanged(body.totalCommentsCount)
            allowComments = body.allowComments
            let mapped = body.items.map { CommentUIRowIOS(dto: $0) }
            if reset {
                items = mapped
                expandedReplies.removeAll()
                expandedCursors.removeAll()
                expandedHasMore.removeAll()
            } else {
                let ids = Set(items.map(\.id))
                items.append(contentsOf: mapped.filter { !ids.contains($0.id) })
            }
            nextCursor = body.nextCursor
            hasMore = body.hasMore
            loadError = nil
        } catch {
            if reset { loadError = "No internet connection" }
        }
        isLoading = false
        isLoadingMore = false
    }

    func loadReplies(rootId: String, initial: Bool) async {
        guard !loadingReplyRoots.contains(rootId) else { return }
        loadingReplyRoots.insert(rootId)
        defer { loadingReplyRoots.remove(rootId) }

        var comps = URLComponents(string: "\(authClient.baseURLString)/v1/comments/posts/\(postId)/roots/\(rootId)/replies")
        var qs = [URLQueryItem(name: "limit", value: "15")]
        if !initial, let cur = expandedCursors[rootId] ?? nil { qs.append(URLQueryItem(name: "cursor", value: cur)) }
        comps?.queryItems = qs
        guard let url = comps?.url,
              let req = authClient.authorizedRequest(url: url, method: "GET") else { return }
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
           let body = try? JSONDecoder().decode(RepliesPageIOS.self, from: data) {
            var current = initial ? [] : (expandedReplies[rootId] ?? [])
            let existing = Set(current.map(\.id))
            current.append(contentsOf: body.items.filter { !existing.contains($0.id) })
            expandedReplies[rootId] = current
            expandedCursors[rootId] = body.nextCursor
            expandedHasMore[rootId] = body.hasMore
        }
    }

    func toggleFollow(targetUserId: String, currentlyFollowing: Bool) async {
        let next = !currentlyFollowing
        applyFollowLocal(userId: targetUserId, following: next)
        onFollowChanged(targetUserId, next)
        guard let url = URL(string: "\(authClient.baseURLString)/v1/reels/users/\(targetUserId)/follow"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        do {
            _ = try await URLSession.shared.data(for: req)
        } catch {
            applyFollowLocal(userId: targetUserId, following: currentlyFollowing)
            onFollowChanged(targetUserId, currentlyFollowing)
            toast = "Couldn't update follow"
        }
    }

    private func applyFollowLocal(userId: String, following: Bool) {
        for i in items.indices {
            if items[i].dto.authorUserId == userId { items[i].dto.isFollowingAuthor = following }
            if var prev = items[i].dto.previewReplies {
                for j in prev.indices where prev[j].authorUserId == userId { prev[j].isFollowingAuthor = following }
                items[i].dto.previewReplies = prev
            }
        }
        for key in expandedReplies.keys {
            expandedReplies[key] = expandedReplies[key]?.map {
                var c = $0; if c.authorUserId == userId { c.isFollowingAuthor = following }; return c
            }
        }
    }

    func toggleLike(commentId: String) async {
        updateNode(commentId) { c in
            c.isLiked.toggle()
            c.likesCount = max(0, c.likesCount + (c.isLiked ? 1 : -1))
        }
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/\(commentId)/like"),
              let req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Resp: Codable { let commentId: String; let isLiked: Bool; let likesCount: Int64 }
        if let (data, _) = try? await URLSession.shared.data(for: req),
           let body = try? JSONDecoder().decode(Resp.self, from: data) {
            updateNode(body.commentId) { c in
                c.isLiked = body.isLiked
                c.likesCount = body.likesCount
            }
        }
    }

    func sendComment(
        text: String,
        parent: CommentItemIOS?,
        photoData: Data?,
        sticker: KlipdropStickerItemIOS?,
        currentUserId: String,
        currentUsername: String,
        currentAvatarUrl: String?,
        postOwnerId: String
    ) async {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty || photoData != nil || sticker != nil else { return }
        let mutationId = UUID().uuidString
        let tempId = "temp_\(mutationId)"
        let mediaKind: String? = photoData != nil ? "PHOTO" : sticker.map {
            $0.category == "stickers" ? "STICKER" : ($0.category == "clips" ? "CLIP" : "GIF")
        }
        let optimistic = CommentItemIOS(
            id: tempId,
            postId: postId,
            authorUserId: currentUserId,
            authorDisplayName: currentUsername,
            authorUsername: currentUsername,
            authorAvatarUrl: currentAvatarUrl,
            authorIsVerified: false,
            isFollowingAuthor: false,
            isPostOwner: currentUserId == postOwnerId,
            isCommentOwner: true,
            parentCommentId: parent?.id,
            rootCommentId: parent?.rootCommentId ?? parent?.id,
            depth: parent == nil ? 0 : min(2, (parent?.depth ?? 0) + 1),
            body: trimmed,
            mediaKind: mediaKind,
            mediaUrl: sticker?.fullUrl,
            mediaPreviewUrl: sticker?.previewUrl,
            mediaWidth: nil,
            mediaHeight: nil,
            isPinned: false,
            likesCount: 0,
            repliesCount: 0,
            isLiked: false,
            isEdited: false,
            createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
            previewReplies: [],
            hasMoreReplies: false,
            remainingRepliesCount: 0
        )

        if parent == nil {
            let pinCount = items.filter(\.dto.isPinned).count
            items.insert(CommentUIRowIOS(dto: optimistic, sendStatus: .sending, localImageData: photoData, clientMutationId: mutationId), at: min(pinCount, items.count))
        } else if let rootId = parent?.rootCommentId ?? parent?.id {
            if expandedReplies[rootId] != nil {
                expandedReplies[rootId]?.append(optimistic)
            } else if let idx = items.firstIndex(where: { $0.id == rootId }) {
                items[idx].dto.repliesCount += 1
                var prev = items[idx].dto.previewReplies ?? []
                if prev.isEmpty { prev = [optimistic] }
                items[idx].dto.previewReplies = prev
            }
        }

        var uploadedKey: String? = nil
        var uploadedW: Int? = nil
        var uploadedH: Int? = nil
        if let photoData {
            if let uploaded = await uploadPhoto(photoData) {
                uploadedKey = uploaded.storageKey
                uploadedW = uploaded.width
                uploadedH = uploaded.height
            } else {
                markStatus(tempId, .failed)
                toast = "Photo upload failed"
                return
            }
        }

        struct Req: Encodable {
            let parentCommentId: String?
            let body: String
            let mediaKind: String?
            let mediaStorageKey: String?
            let mediaExternalUrl: String?
            let mediaPreviewUrl: String?
            let mediaWidth: Int?
            let mediaHeight: Int?
            let clientMutationId: String
        }
        struct Resp: Decodable {
            let comment: CommentItemIOS
            let totalCommentsCount: Int64
            let wasFirstComment: Bool
        }
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/posts/\(postId)"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else {
            markStatus(tempId, .failed); return
        }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONEncoder().encode(Req(
            parentCommentId: parent?.id,
            body: trimmed,
            mediaKind: mediaKind,
            mediaStorageKey: uploadedKey,
            mediaExternalUrl: sticker?.fullUrl,
            mediaPreviewUrl: sticker?.previewUrl,
            mediaWidth: uploadedW,
            mediaHeight: uploadedH,
            clientMutationId: mutationId
        ))
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let body = try? JSONDecoder().decode(Resp.self, from: data) else {
                markStatus(tempId, .failed)
                return
            }
            totalCommentsCount = body.totalCommentsCount
            onCountChanged(body.totalCommentsCount)
            replaceTemp(tempId: tempId, saved: body.comment)
            celebrationBurst = body.wasFirstComment
            celebrationTrigger += 1
        } catch {
            markStatus(tempId, .failed)
            toast = "No internet connection"
        }
    }

    func editComment(commentId: String, newBody: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/\(commentId)"),
              var req = authClient.authorizedRequest(url: url, method: "PATCH") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONEncoder().encode(["body": newBody])
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
           let updated = try? JSONDecoder().decode(CommentItemIOS.self, from: data) {
            updateNode(commentId) { $0 = updated }
            toast = "Updated"
        }
    }

    func deleteComment(commentId: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/\(commentId)"),
              let req = authClient.authorizedRequest(url: url, method: "DELETE") else { return }
        struct Resp: Decodable { let totalCommentsCount: Int64 }
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
           let body = try? JSONDecoder().decode(Resp.self, from: data) {
            items.removeAll { $0.id == commentId }
            for i in items.indices {
                items[i].dto.previewReplies?.removeAll { $0.id == commentId || $0.parentCommentId == commentId }
            }
            for k in expandedReplies.keys {
                expandedReplies[k]?.removeAll { $0.id == commentId || $0.parentCommentId == commentId }
            }
            totalCommentsCount = body.totalCommentsCount
            onCountChanged(body.totalCommentsCount)
            toast = "Deleted"
        }
    }

    func togglePin(_ target: CommentItemIOS, pin: Bool, replaceExisting: Bool) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/posts/\(postId)/\(target.id)/pin"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Body: Encodable { let pinned: Bool; let replaceExisting: Bool }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONEncoder().encode(Body(pinned: pin, replaceExisting: replaceExisting))
        if let (data, resp) = try? await URLSession.shared.data(for: req),
           let http = resp as? HTTPURLResponse {
            if (200...299).contains(http.statusCode) {
                for i in items.indices {
                    if items[i].id == target.id { items[i].dto.isPinned = pin }
                    else if pin { items[i].dto.isPinned = false }
                }
                items.sort { $0.dto.isPinned && !$1.dto.isPinned }
                toast = pin ? "Pinned" : "Unpinned"
            } else if http.statusCode == 409,
                      let conflict = try? JSONDecoder().decode(PinConflictIOS.self, from: data) {
                pinConflict = (target, conflict)
            }
        }
    }

    func reportComment(commentId: String, reasonCode: String, details: String) async {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/\(commentId)/report"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return }
        struct Body: Encodable { let reasonCode: String; let details: String }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONEncoder().encode(Body(reasonCode: reasonCode, details: details))
        if let (_, resp) = try? await URLSession.shared.data(for: req),
           let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) {
            toast = "Reported"
        }
    }

    private func uploadPhoto(_ data: Data) async -> (storageKey: String, width: Int, height: Int)? {
        guard let url = URL(string: "\(authClient.baseURLString)/v1/comments/posts/\(postId)/photo"),
              var req = authClient.authorizedRequest(url: url, method: "POST") else { return nil }
        let boundary = "Boundary-\(UUID().uuidString)"
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        var body = Data()
        body.append("--\(boundary)\r\n".data(using: .utf8)!)
        body.append("Content-Disposition: form-data; name=\"photo\"; filename=\"comment.jpg\"\r\n".data(using: .utf8)!)
        body.append("Content-Type: image/jpeg\r\n\r\n".data(using: .utf8)!)
        body.append(data)
        body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
        req.httpBody = body
        struct Resp: Decodable { let storageKey: String; let width: Int; let height: Int }
        guard let (respData, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let parsed = try? JSONDecoder().decode(Resp.self, from: respData) else { return nil }
        return (parsed.storageKey, parsed.width, parsed.height)
    }

    private func markStatus(_ tempId: String, _ status: CommentSendStatusIOS) {
        if let idx = items.firstIndex(where: { $0.id == tempId }) {
            items[idx].sendStatus = status
        }
    }

    private func replaceTemp(tempId: String, saved: CommentItemIOS) {
        if let rootId = saved.rootCommentId {
            if var list = expandedReplies[rootId], let idx = list.firstIndex(where: { $0.id == tempId }) {
                list[idx] = saved
                expandedReplies[rootId] = list
            } else if let rIdx = items.firstIndex(where: { $0.id == rootId }),
                      var prev = items[rIdx].dto.previewReplies,
                      let pIdx = prev.firstIndex(where: { $0.id == tempId }) {
                prev[pIdx] = saved
                items[rIdx].dto.previewReplies = prev
            }
        } else if let idx = items.firstIndex(where: { $0.id == tempId }) {
            items[idx] = CommentUIRowIOS(dto: saved, sendStatus: .sent)
        }
    }

    private func updateNode(_ commentId: String, mutate: (inout CommentItemIOS) -> Void) {
        for i in items.indices {
            if items[i].id == commentId { mutate(&items[i].dto) }
            if var prev = items[i].dto.previewReplies {
                for j in prev.indices where prev[j].id == commentId { mutate(&prev[j]) }
                items[i].dto.previewReplies = prev
            }
        }
        for key in expandedReplies.keys {
            expandedReplies[key] = expandedReplies[key]?.map {
                var copy = $0; if copy.id == commentId { mutate(&copy) }; return copy
            }
        }
    }

    static func searchKlipdrop(category: String, query: String) async -> [KlipdropStickerItemIOS] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "happy" : query
        guard let encoded = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "https://open-mood-sticker-atlas.lovable.app/api/\(category)?q=\(encoded)&limit=24") else { return [] }
        guard let (data, resp) = try? await URLSession.shared.data(from: url),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) else { return [] }
        let arr: [[String: Any]]
        if let direct = json as? [[String: Any]] { arr = direct }
        else if let dict = json as? [String: Any] {
            arr = (dict["items"] as? [[String: Any]]) ?? (dict["results"] as? [[String: Any]]) ?? []
        } else { return [] }
        let allowed = ["klipy.com", "open-mood-sticker-atlas.lovable.app", "lovable.app", "tenor.com", "giphy.com"]
        return arr.compactMap { obj in
            let file = obj["file"] as? [String: Any]
            let hd = (file?["hd"] as? [String: Any])?["webp"] as? [String: Any]
            let sm = (file?["sm"] as? [String: Any])?["webp"] as? [String: Any]
            let full = (hd?["url"] as? String) ?? (obj["fullUrl"] as? String) ?? (obj["url"] as? String) ?? ""
            let prev = (sm?["url"] as? String) ?? (obj["previewUrl"] as? String) ?? full
            guard let host = URL(string: full)?.host?.lowercased(),
                  full.hasPrefix("https://"),
                  allowed.contains(where: { host == $0 || host.hasSuffix(".\($0)") }) else { return nil }
            let id = (obj["id"] as? String) ?? UUID().uuidString
            let title = (obj["title"] as? String) ?? category
            return KlipdropStickerItemIOS(id: id, category: category, title: title, previewUrl: prev, fullUrl: full)
        }
    }
}
