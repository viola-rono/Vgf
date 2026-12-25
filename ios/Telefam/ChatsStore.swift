import Foundation
import CryptoKit
import CommonCrypto
import AVFoundation
import SwiftUI

#if canImport(LibSignalClient)
import LibSignalClient
#endif

// MARK: - Models

enum ChatMessageType: String, Codable {
    case text, gif, sticker, clip, voice, system
}

enum ChatDeliveryStatus: String, Codable {
    case pending = "PENDING"
    case sent = "SENT"
    case delivered = "DELIVERED"
    case read = "READ"
    case viewOnceConsumed = "VIEW_ONCE_CONSUMED"
    case failed = "FAILED"
}

struct KlipdropItemDTO: Codable, Identifiable, Equatable {
    let id: String
    let title: String
    let type: String
    let preview: String
    let download: String
    let ext: String
}

struct KlipdropSearchDTO: Codable {
    let items: [KlipdropItemDTO]
}

enum ChatPrivacyToggleOption: String, Codable, CaseIterable, Identifiable {
    case anyone = "ANYONE"
    case noOne = "NO_ONE"
    var id: String { rawValue }
    var isEnabled: Bool { self == .anyone }
    static func fromBool(_ value: Bool) -> ChatPrivacyToggleOption { value ? .anyone : .noOne }
}

enum WhoCanMessageOptionIOS: String, Codable, CaseIterable, Identifiable {
    case anyone = "ANYONE"
    case friends = "FRIENDS"
    case nobody = "NOBODY"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .anyone: return "Anyone"
        case .friends: return "Friends"
        case .nobody: return "Nobody"
        }
    }
}

struct ChatPrivacySettingsIOS: Codable, Equatable {
    var readReceipts: ChatPrivacyToggleOption = .anyone
    var deliveryStatus: ChatPrivacyToggleOption = .anyone
    var typingIndicators: ChatPrivacyToggleOption = .anyone
    var whoCanScreenshot: ChatPrivacyToggleOption = .anyone
    var whoCanShareChats: ChatPrivacyToggleOption = .anyone
    var whoCanSaveMedia: ChatPrivacyToggleOption = .anyone
    var whoCanCopyMessage: ChatPrivacyToggleOption = .anyone
    var onlineIndicators: ChatPrivacyToggleOption = .anyone
    var lastSeen: ChatPrivacyToggleOption = .anyone
    var whoCanMessage: WhoCanMessageOptionIOS = .anyone
}

struct EffectiveChatPrivacyIOS: Codable, Equatable {
    var showReadReceipts: Bool = true
    var showDeliveryStatus: Bool = true
    var showTyping: Bool = true
    var canScreenshot: Bool = true
    var canShareChats: Bool = true
    var canSaveMedia: Bool = true
    var canCopyMessage: Bool = true
    var showOnline: Bool = true
    var showLastSeen: Bool = true

    static let allAllowed = EffectiveChatPrivacyIOS()
}

struct ChatConversationItem: Identifiable, Codable, Equatable {
    let conversationId: String
    let peerUserId: String
    let peerDisplayName: String
    let peerUsername: String
    var peerAvatarUrl: String?
    var peerNickname: String?
    var isOnline: Bool
    var lastSeenEpochSec: Int64?
    var isTyping: Bool = false
    var isBlockedByViewer: Bool
    var isBlockedByPeer: Bool
    var isMuted: Bool
    var disappearingSeconds: Int
    var lastMessagePreview: String
    var lastMessageFromMe: Bool
    var lastMessageStatus: ChatDeliveryStatus
    var lastMessageIsViewOnce: Bool
    var lastMessageTimestampMs: Int64
    var unreadCount: Int
    var requestStatus: String = "ACCEPTED"
    var requestedById: String? = nil
    var peerLastReadAtEpochMs: Int64 = 0
    var peerLastDeliveredAtEpochMs: Int64 = 0
    var effectivePrivacy: EffectiveChatPrivacyIOS = .allAllowed

    var id: String { conversationId }
    var effectiveDisplayName: String {
        if let nick = peerNickname, !nick.isEmpty { return nick }
        return peerDisplayName
    }
    var visibleAvatarUrl: String? {
        (isBlockedByViewer || isBlockedByPeer) ? nil : peerAvatarUrl
    }
    var initialLetter: String {
        let base = effectiveDisplayName.trimmingCharacters(in: .whitespacesAndNewlines)
        return String((base.first ?? peerUsername.first ?? "?")).uppercased()
    }

    enum CodingKeys: String, CodingKey {
        case conversationId, peerUserId, peerDisplayName, peerUsername
        case peerAvatarUrl, peerNickname, isOnline, lastSeenEpochSec, isTyping
        case isBlockedByViewer, isBlockedByPeer, isMuted, disappearingSeconds
        case lastMessagePreview, lastMessageFromMe, lastMessageStatus
        case lastMessageIsViewOnce, lastMessageTimestampMs, unreadCount
        case requestStatus, requestedById, peerLastReadAtEpochMs
        case peerLastDeliveredAtEpochMs, effectivePrivacy
    }

    init(
        conversationId: String,
        peerUserId: String,
        peerDisplayName: String,
        peerUsername: String,
        peerAvatarUrl: String? = nil,
        peerNickname: String? = nil,
        isOnline: Bool = false,
        lastSeenEpochSec: Int64? = nil,
        isTyping: Bool = false,
        isBlockedByViewer: Bool = false,
        isBlockedByPeer: Bool = false,
        isMuted: Bool = false,
        disappearingSeconds: Int = 0,
        lastMessagePreview: String = "",
        lastMessageFromMe: Bool = false,
        lastMessageStatus: ChatDeliveryStatus = .sent,
        lastMessageIsViewOnce: Bool = false,
        lastMessageTimestampMs: Int64 = 0,
        unreadCount: Int = 0,
        requestStatus: String = "ACCEPTED",
        requestedById: String? = nil,
        peerLastReadAtEpochMs: Int64 = 0,
        peerLastDeliveredAtEpochMs: Int64 = 0,
        effectivePrivacy: EffectiveChatPrivacyIOS = .allAllowed
    ) {
        self.conversationId = conversationId
        self.peerUserId = peerUserId
        self.peerDisplayName = peerDisplayName
        self.peerUsername = peerUsername
        self.peerAvatarUrl = peerAvatarUrl
        self.peerNickname = peerNickname
        self.isOnline = isOnline
        self.lastSeenEpochSec = lastSeenEpochSec
        self.isTyping = isTyping
        self.isBlockedByViewer = isBlockedByViewer
        self.isBlockedByPeer = isBlockedByPeer
        self.isMuted = isMuted
        self.disappearingSeconds = disappearingSeconds
        self.lastMessagePreview = lastMessagePreview
        self.lastMessageFromMe = lastMessageFromMe
        self.lastMessageStatus = lastMessageStatus
        self.lastMessageIsViewOnce = lastMessageIsViewOnce
        self.lastMessageTimestampMs = lastMessageTimestampMs
        self.unreadCount = unreadCount
        self.requestStatus = requestStatus
        self.requestedById = requestedById
        self.peerLastReadAtEpochMs = peerLastReadAtEpochMs
        self.peerLastDeliveredAtEpochMs = peerLastDeliveredAtEpochMs
        self.effectivePrivacy = effectivePrivacy
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        conversationId = try c.decode(String.self, forKey: .conversationId)
        peerUserId = try c.decode(String.self, forKey: .peerUserId)
        peerDisplayName = try c.decode(String.self, forKey: .peerDisplayName)
        peerUsername = try c.decode(String.self, forKey: .peerUsername)
        peerAvatarUrl = try c.decodeIfPresent(String.self, forKey: .peerAvatarUrl)
        peerNickname = try c.decodeIfPresent(String.self, forKey: .peerNickname)
        isOnline = try c.decodeIfPresent(Bool.self, forKey: .isOnline) ?? false
        lastSeenEpochSec = try c.decodeIfPresent(Int64.self, forKey: .lastSeenEpochSec)
        isTyping = try c.decodeIfPresent(Bool.self, forKey: .isTyping) ?? false
        isBlockedByViewer = try c.decodeIfPresent(Bool.self, forKey: .isBlockedByViewer) ?? false
        isBlockedByPeer = try c.decodeIfPresent(Bool.self, forKey: .isBlockedByPeer) ?? false
        isMuted = try c.decodeIfPresent(Bool.self, forKey: .isMuted) ?? false
        disappearingSeconds = try c.decodeIfPresent(Int.self, forKey: .disappearingSeconds) ?? 0
        lastMessagePreview = try c.decodeIfPresent(String.self, forKey: .lastMessagePreview) ?? ""
        lastMessageFromMe = try c.decodeIfPresent(Bool.self, forKey: .lastMessageFromMe) ?? false
        lastMessageStatus = try c.decodeIfPresent(ChatDeliveryStatus.self, forKey: .lastMessageStatus) ?? .sent
        lastMessageIsViewOnce = try c.decodeIfPresent(Bool.self, forKey: .lastMessageIsViewOnce) ?? false
        lastMessageTimestampMs = try c.decodeIfPresent(Int64.self, forKey: .lastMessageTimestampMs) ?? 0
        unreadCount = try c.decodeIfPresent(Int.self, forKey: .unreadCount) ?? 0
        requestStatus = try c.decodeIfPresent(String.self, forKey: .requestStatus) ?? "ACCEPTED"
        requestedById = try c.decodeIfPresent(String.self, forKey: .requestedById)
        peerLastReadAtEpochMs = try c.decodeIfPresent(Int64.self, forKey: .peerLastReadAtEpochMs) ?? 0
        peerLastDeliveredAtEpochMs = try c.decodeIfPresent(Int64.self, forKey: .peerLastDeliveredAtEpochMs) ?? 0
        effectivePrivacy = try c.decodeIfPresent(EffectiveChatPrivacyIOS.self, forKey: .effectivePrivacy) ?? .allAllowed
    }
}

struct ChatMessageItem: Identifiable, Codable, Equatable {
    let messageId: String
    let conversationId: String
    let senderId: String
    let isFromMe: Bool
    let serverSeq: Int64
    let msgType: ChatMessageType
    var bodyText: String
    var mediaUrl: String?
    var mediaBlobId: String?
    var voiceDurationMs: Int64
    var replySnippet: String?
    var isViewOnce: Bool
    var viewOnceConsumed: Bool
    var timestampMs: Int64
    var status: ChatDeliveryStatus
    var clientIdempotencyKey: String

    var id: String { messageId }
}

// MARK: - Zero-Knowledge PIN Crypto (PBKDF2-HMAC-SHA256 + AES-256-GCM)

struct PinBackupCryptoIOS {
    static let iterations: UInt32 = 210_000

    static func wrap(pin: String, plaintext: Data) -> (saltB64: String, blobB64: String)? {
        var salt = Data(count: 16)
        let rc = salt.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, 16, $0.baseAddress!) }
        guard rc == errSecSuccess, let key = deriveKey(pin: pin, salt: salt, iterations: iterations) else { return nil }
        guard let sealed = try? AES.GCM.seal(plaintext, using: key), let combined = sealed.combined else { return nil }
        return (salt.base64EncodedString(), combined.base64EncodedString())
    }

    static func unwrap(pin: String, saltB64: String, iterations: UInt32, blobB64: String) -> Data? {
        guard let salt = Data(base64Encoded: saltB64),
              let combined = Data(base64Encoded: blobB64),
              let key = deriveKey(pin: pin, salt: salt, iterations: iterations),
              let box = try? AES.GCM.SealedBox(combined: combined) else { return nil }
        return try? AES.GCM.open(box, using: key)
    }

    private static func deriveKey(pin: String, salt: Data, iterations: UInt32) -> SymmetricKey? {
        guard let pinData = pin.data(using: .utf8) else { return nil }
        var derived = [UInt8](repeating: 0, count: 32)
        let status = salt.withUnsafeBytes { saltBytes in
            pinData.withUnsafeBytes { passBytes in
                CCKeyDerivationPBKDF(
                    CCPBKDFAlgorithm(kCCPBKDF2),
                    passBytes.bindMemory(to: Int8.self).baseAddress,
                    pinData.count,
                    saltBytes.bindMemory(to: UInt8.self).baseAddress,
                    salt.count,
                    CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256),
                    iterations,
                    &derived,
                    derived.count
                )
            }
        }
        return status == kCCSuccess ? SymmetricKey(data: derived) : nil
    }
}

// MARK: - Klipdrop Public API Client (Strict klipy.com HTTPS allowlist)

final class KlipdropClient {
    static let shared = KlipdropClient()
    private let baseURL = "https://open-mood-sticker-atlas.lovable.app"
    private let session = URLSession.shared

    static func isSafeKlipyMediaURL(_ raw: String?) -> Bool {
        guard let raw, let url = URL(string: raw),
              url.scheme?.lowercased() == "https",
              let host = url.host?.lowercased() else { return false }
        return host == "klipy.com" || host.hasSuffix(".klipy.com")
    }

    func search(type: String, query: String, perPage: Int = 24) async -> [KlipdropItemDTO] {
        var comps = URLComponents(string: "\(baseURL)/api/public/search")
        comps?.queryItems = [
            URLQueryItem(name: "type", value: type),
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "page", value: "1"),
            URLQueryItem(name: "per_page", value: "\(min(max(perPage, 1), 50))")
        ]
        guard let url = comps?.url else { return [] }
        let cacheKey = "klipdrop_\(type)_\(query.lowercased())"
        do {
            let (data, res) = try await session.data(from: url)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return loadCached(cacheKey) }
            let decoded = try JSONDecoder().decode(KlipdropSearchDTO.self, from: data)
            let safe = decoded.items.filter { Self.isSafeKlipyMediaURL($0.preview) }
            if let encoded = try? JSONEncoder().encode(safe) {
                UserDefaults.standard.set(encoded, forKey: cacheKey)
            }
            return safe
        } catch {
            return loadCached(cacheKey)
        }
    }

    func greetingSticker() async -> KlipdropItemDTO? {
        let items = await search(type: "stickers", query: "hello wave", perPage: 12)
        return items.randomElement()
    }

    private func loadCached(_ key: String) -> [KlipdropItemDTO] {
        guard let data = UserDefaults.standard.data(forKey: key),
              let items = try? JSONDecoder().decode([KlipdropItemDTO].self, from: data) else { return [] }
        return items
    }
}

// MARK: - Voice Recorder w/ View-Once Auto-Delete

final class VoiceNoteManager: NSObject, ObservableObject, AVAudioPlayerDelegate {
    @Published var isRecording = false
    @Published var playingMessageId: String?

    private var recorder: AVAudioRecorder?
    private var player: AVAudioPlayer?
    private var currentURL: URL?
    private var recordStart: Date?
    private var viewOnceCallback: (() -> Void)?

    func startRecording() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try? session.setActive(true)
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("vn_\(UUID().uuidString).m4a")
        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatMPEG4AAC),
            AVSampleRateKey: 24_000,
            AVNumberOfChannelsKey: 1,
            AVEncoderAudioQualityKey: AVAudioQuality.medium.rawValue
        ]
        recorder = try? AVAudioRecorder(url: url, settings: settings)
        recorder?.record()
        currentURL = url
        recordStart = Date()
        isRecording = true
    }

    func stopAndDraft() -> (url: URL, durationMs: Int64)? {
        recorder?.stop()
        recorder = nil
        isRecording = false
        guard let url = currentURL, let start = recordStart else { return nil }
        let ms = Int64(Date().timeIntervalSince(start) * 1000)
        guard ms >= 450 else {
            try? FileManager.default.removeItem(at: url)
            return nil
        }
        return (url, ms)
    }

    func cancelRecording() {
        recorder?.stop()
        recorder = nil
        isRecording = false
        if let url = currentURL {
            try? FileManager.default.removeItem(at: url)
        }
        currentURL = nil
    }

    func play(fileURL: URL, messageId: String, isViewOnce: Bool, onViewOnceComplete: (() -> Void)? = nil) {
        stopPlayback()
        guard let p = try? AVAudioPlayer(contentsOf: fileURL) else { return }
        p.delegate = self
        player = p
        playingMessageId = messageId
        viewOnceCallback = isViewOnce ? {
            try? FileManager.default.removeItem(at: fileURL)
            onViewOnceComplete?()
        } : nil
        p.play()
    }

    func stopPlayback() {
        player?.stop()
        player = nil
        playingMessageId = nil
        viewOnceCallback = nil
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        let cb = viewOnceCallback
        stopPlayback()
        cb?()
    }
}

// MARK: - Privacy Helpers

enum MessageTickStateIOS {
    case pending, failed, sent, delivered, read
}

enum ChatPrivacyIOSHelpers {
    static func formatBadgeCount(_ count: Int) -> String? {
        if count <= 0 { return nil }
        return count > 99 ? "99+" : "\(count)"
    }

    static func resolveTickState(
        status: ChatDeliveryStatus,
        timestampMs: Int64,
        peerLastReadAtMs: Int64,
        peerLastDeliveredAtMs: Int64,
        showReadReceipts: Bool,
        showDeliveryStatus: Bool
    ) -> MessageTickStateIOS {
        switch status {
        case .pending: return .pending
        case .failed: return .failed
        case .read, .viewOnceConsumed:
            return showReadReceipts ? .read : (showDeliveryStatus ? .delivered : .sent)
        case .delivered:
            if showReadReceipts && peerLastReadAtMs > 0 && timestampMs <= peerLastReadAtMs { return .read }
            return showDeliveryStatus ? .delivered : .sent
        case .sent:
            if showReadReceipts && peerLastReadAtMs > 0 && timestampMs <= peerLastReadAtMs { return .read }
            if showDeliveryStatus && peerLastDeliveredAtMs > 0 && timestampMs <= peerLastDeliveredAtMs { return .delivered }
            return .sent
        }
    }
}

// MARK: - Observable Chats Store (WebSocket + Offline Queue + Block Masking)

@MainActor
final class ChatsStore: ObservableObject {
    @Published var conversations: [ChatConversationItem] = []
    @Published var messageRequests: [ChatConversationItem] = []
    @Published var pendingRequestCount = 0
    @Published var isLoadingRequests = false
    @Published var privacySettings = ChatPrivacySettingsIOS()
    @Published var messagesByConvo: [String: [ChatMessageItem]] = [:]
    @Published var isSyncing = false
    @Published var hasPinBackup = false
    @Published var tabBadgeHiddenUpTo = 0

    var totalUnread: Int { conversations.reduce(0) { $0 + $1.unreadCount } }
    var visibleTabBadge: Int { totalUnread > tabBadgeHiddenUpTo ? totalUnread : 0 }

    private var wsTask: URLSessionWebSocketTask?
    private weak var authClient: TelefamAuthClient?
    private var ownerUserId: String = ""

    func attach(authClient: TelefamAuthClient, ownerUserId: String) {
        self.authClient = authClient
        self.ownerUserId = ownerUserId
        loadCachedConversations()
        loadCachedPrivacy()
        connectWebSocket()
        Task {
            await refreshConversations()
            await refreshPendingRequestCount()
            await fetchPrivacySettings()
        }
    }

    func detachAndWipe() {
        wsTask?.cancel(with: .normalClosure, reason: nil)
        wsTask = nil
        conversations = []
        messageRequests = []
        pendingRequestCount = 0
        isLoadingRequests = false
        privacySettings = ChatPrivacySettingsIOS()
        messagesByConvo = [:]
        tabBadgeHiddenUpTo = 0
        hasPinBackup = false
    }

    func wipeForLogout() {
        if !ownerUserId.isEmpty {
            UserDefaults.standard.removeObject(forKey: cacheKey())
            UserDefaults.standard.removeObject(forKey: privacyCacheKey())
        }
        detachAndWipe()
        ownerUserId = ""
    }

    func clearTabBadgeOnly() {
        tabBadgeHiddenUpTo = totalUnread
    }

    func refreshConversations() async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats?limit=50&offset=0"),
              let req = client.authorizedRequest(url: url, method: "GET") else { return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return }
            struct Wrapper: Codable {
                let items: [ChatConversationItem]
                let pendingRequestCount: Int?
            }
            if let decoded = try? JSONDecoder().decode(Wrapper.self, from: data) {
                conversations = decoded.items
                if let count = decoded.pendingRequestCount {
                    pendingRequestCount = max(0, count)
                }
                saveCachedConversations()
            }
        } catch {
            // Preserve offline cache
        }
    }

    func refreshPendingRequestCount() async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/requests/count"),
              let req = client.authorizedRequest(url: url, method: "GET") else { return }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return }
            struct CountRes: Codable { let count: Int }
            if let decoded = try? JSONDecoder().decode(CountRes.self, from: data) {
                pendingRequestCount = max(0, decoded.count)
            }
        } catch {
            // Keep existing count
        }
    }

    func refreshMessageRequests() async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/requests?limit=50&offset=0"),
              let req = client.authorizedRequest(url: url, method: "GET") else { return }
        isLoadingRequests = true
        defer { isLoadingRequests = false }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return }
            struct Wrapper: Codable { let items: [ChatConversationItem] }
            if let decoded = try? JSONDecoder().decode(Wrapper.self, from: data) {
                messageRequests = decoded.items
                pendingRequestCount = decoded.items.count
            }
        } catch {
            // Preserve cached list
        }
    }

    func acceptMessageRequest(_ conversationId: String) async -> Bool {
        let ok = await postRequestAction(conversationId: conversationId, action: "accept")
        if ok {
            messageRequests.removeAll { $0.conversationId == conversationId }
            pendingRequestCount = max(0, messageRequests.count)
            await refreshConversations()
        }
        return ok
    }

    func deleteMessageRequest(_ conversationId: String) async -> Bool {
        let ok = await postRequestAction(conversationId: conversationId, action: "delete")
        if ok {
            messageRequests.removeAll { $0.conversationId == conversationId }
            pendingRequestCount = max(0, messageRequests.count)
        }
        return ok
    }

    func blockMessageRequest(_ conversationId: String) async -> Bool {
        let ok = await postRequestAction(conversationId: conversationId, action: "block")
        if ok {
            messageRequests.removeAll { $0.conversationId == conversationId }
            pendingRequestCount = max(0, messageRequests.count)
            await refreshConversations()
        }
        return ok
    }

    private func postRequestAction(conversationId: String, action: String) async -> Bool {
        guard let client = authClient,
              let encodedId = conversationId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed),
              let url = URL(string: "\(client.baseURLString)/v1/chats/requests/\(encodedId)/\(action)"),
              let req = client.authorizedRequest(url: url, method: "POST") else { return false }
        do {
            let (_, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse else { return false }
            return (200...299).contains(http.statusCode)
        } catch {
            return false
        }
    }

    func fetchPrivacySettings() async {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/privacy"),
              let req = client.authorizedRequest(url: url, method: "GET") else { return }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, http.statusCode == 200 else { return }
            if let decoded = try? JSONDecoder().decode(ChatPrivacySettingsIOS.self, from: data) {
                privacySettings = decoded
                saveCachedPrivacy()
            }
        } catch {
            // Keep cached privacy settings
        }
    }

    func updatePrivacySettings(_ next: ChatPrivacySettingsIOS) async -> Bool {
        let previous = privacySettings
        privacySettings = next
        saveCachedPrivacy()
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/privacy"),
              var req = client.authorizedRequest(url: url, method: "PUT"),
              let body = try? JSONEncoder().encode(next) else {
            privacySettings = previous
            saveCachedPrivacy()
            return false
        }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = body
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                privacySettings = previous
                saveCachedPrivacy()
                return false
            }
            if let decoded = try? JSONDecoder().decode(ChatPrivacySettingsIOS.self, from: data) {
                privacySettings = decoded
                saveCachedPrivacy()
            }
            await refreshConversations()
            return true
        } catch {
            // Preserve local choice when offline
            return true
        }
    }

    func ensureConversation(peerUserId: String) async -> String? {
        if let existing = conversations.first(where: { $0.peerUserId == peerUserId }) {
            return existing.conversationId
        }
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/conversations"),
              var req = client.authorizedRequest(url: url, method: "POST") else { return nil }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        struct ReqBody: Codable { let peerUserId: String }
        struct RespBody: Codable { let conversationId: String }
        req.httpBody = try? JSONEncoder().encode(ReqBody(peerUserId: peerUserId))
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode),
                  let decoded = try? JSONDecoder().decode(RespBody.self, from: data) else { return nil }
            return decoded.conversationId
        } catch {
            return nil
        }
    }

    func sendText(conversationId: String, peerUserId: String, text: String, replySnippet: String? = nil) async {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let idem = UUID().uuidString
        let localMsg = ChatMessageItem(
            messageId: "local_\(idem)",
            conversationId: conversationId,
            senderId: ownerUserId,
            isFromMe: true,
            serverSeq: Int64.max / 2,
            msgType: .text,
            bodyText: trimmed,
            voiceDurationMs: 0,
            replySnippet: replySnippet,
            isViewOnce: false,
            viewOnceConsumed: false,
            timestampMs: Int64(Date().timeIntervalSince1970 * 1000),
            status: .pending,
            clientIdempotencyKey: idem
        )
        var arr = messagesByConvo[conversationId] ?? []
        arr.append(localMsg)
        messagesByConvo[conversationId] = arr
        enqueueOfflineOutbox(localMsg, peerUserId: peerUserId)
    }

    func sendKlipdrop(conversationId: String, peerUserId: String, item: KlipdropItemDTO, type: ChatMessageType) async {
        let idem = UUID().uuidString
        let localMsg = ChatMessageItem(
            messageId: "local_\(idem)",
            conversationId: conversationId,
            senderId: ownerUserId,
            isFromMe: true,
            serverSeq: Int64.max / 2,
            msgType: type,
            bodyText: item.title,
            mediaUrl: item.preview,
            voiceDurationMs: 0,
            isViewOnce: false,
            viewOnceConsumed: false,
            timestampMs: Int64(Date().timeIntervalSince1970 * 1000),
            status: .pending,
            clientIdempotencyKey: idem
        )
        var arr = messagesByConvo[conversationId] ?? []
        arr.append(localMsg)
        messagesByConvo[conversationId] = arr
        enqueueOfflineOutbox(localMsg, peerUserId: peerUserId)
    }

    func markRead(conversationId: String) {
        if let idx = conversations.firstIndex(where: { $0.conversationId == conversationId }) {
            conversations[idx].unreadCount = 0
            saveCachedConversations()
        }
    }

    func toggleBlock(peerUserId: String, conversationId: String) async {
        guard let idx = conversations.firstIndex(where: { $0.conversationId == conversationId }) else { return }
        let next = !conversations[idx].isBlockedByViewer
        conversations[idx].isBlockedByViewer = next
        if next { conversations[idx].peerAvatarUrl = nil }
        saveCachedConversations()
    }

    private func connectWebSocket() {
        guard let client = authClient,
              let wsURL = URL(string: client.baseURLString
                .replacingOccurrences(of: "https://", with: "wss://")
                .replacingOccurrences(of: "http://", with: "ws://") + "/v1/ws/chat"),
              let req = client.authorizedRequest(url: wsURL, method: "GET") else { return }
        let task = URLSession.shared.webSocketTask(with: req)
        wsTask = task
        task.resume()
        listenSocket(task)
    }

    private func listenSocket(_ task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            guard let self else { return }
            if case .success(let message) = result {
                var rawText: String?
                if case .string(let s) = message { rawText = s }
                else if case .data(let d) = message { rawText = String(data: d, encoding: .utf8) }
                Task { @MainActor in
                    await self.handleSocketPayload(rawText)
                }
                self.listenSocket(task)
            }
        }
    }

    private func handleSocketPayload(_ rawText: String?) async {
        guard let rawText,
              let data = rawText.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let type = json["type"] as? String else {
            await refreshConversations()
            return
        }
        switch type {
        case "message_request", "message_request_resolved":
            if let count = json["pendingRequestCount"] as? Int {
                pendingRequestCount = max(0, count)
            }
            await refreshMessageRequests()
        case "request_accepted":
            await refreshConversations()
            await refreshPendingRequestCount()
        case "read_receipt":
            if let convId = json["conversationId"] as? String,
               let ts = json["readUpToEpochMs"] as? Int64,
               let idx = conversations.firstIndex(where: { $0.conversationId == convId }) {
                conversations[idx].peerLastReadAtEpochMs = max(conversations[idx].peerLastReadAtEpochMs, ts)
                saveCachedConversations()
            }
        case "delivery_receipt":
            if let convId = json["conversationId"] as? String,
               let ts = json["deliveredUpToEpochMs"] as? Int64,
               let idx = conversations.firstIndex(where: { $0.conversationId == convId }) {
                conversations[idx].peerLastDeliveredAtEpochMs = max(conversations[idx].peerLastDeliveredAtEpochMs, ts)
                saveCachedConversations()
            }
        case "typing":
            if let senderId = json["senderId"] as? String,
               let isTyping = json["isTyping"] as? Bool,
               let idx = conversations.firstIndex(where: { $0.peerUserId == senderId }) {
                conversations[idx].isTyping = isTyping && conversations[idx].effectivePrivacy.showTyping
            }
        default:
            await refreshConversations()
        }
    }

    private func cacheKey() -> String { "telefam_chats_\(ownerUserId)" }
    private func privacyCacheKey() -> String { "telefam_chat_privacy_\(ownerUserId)" }

    private func saveCachedConversations() {
        if let data = try? JSONEncoder().encode(conversations) {
            UserDefaults.standard.set(data, forKey: cacheKey())
        }
    }

    private func loadCachedConversations() {
        if let data = UserDefaults.standard.data(forKey: cacheKey()),
           let decoded = try? JSONDecoder().decode([ChatConversationItem].self, from: data) {
            conversations = decoded
        }
    }

    private func saveCachedPrivacy() {
        if let data = try? JSONEncoder().encode(privacySettings) {
            UserDefaults.standard.set(data, forKey: privacyCacheKey())
        }
    }

    private func loadCachedPrivacy() {
        if let data = UserDefaults.standard.data(forKey: privacyCacheKey()),
           let decoded = try? JSONDecoder().decode(ChatPrivacySettingsIOS.self, from: data) {
            privacySettings = decoded
        }
    }

    func retryMessage(conversationId: String, peerUserId: String, messageId: String) async {
        guard var arr = messagesByConvo[conversationId],
              let idx = arr.firstIndex(where: { $0.messageId == messageId && $0.isFromMe }) else { return }
        arr[idx].status = .pending
        messagesByConvo[conversationId] = arr
        if let cIdx = conversations.firstIndex(where: { $0.conversationId == conversationId }) {
            conversations[cIdx].lastMessageStatus = .pending
            saveCachedConversations()
        }
        enqueueOfflineOutbox(arr[idx], peerUserId: peerUserId)
    }

    private func markMessageStatus(conversationId: String, messageId: String, status: ChatDeliveryStatus) {
        if var arr = messagesByConvo[conversationId],
           let idx = arr.firstIndex(where: { $0.messageId == messageId }) {
            arr[idx].status = status
            messagesByConvo[conversationId] = arr
        }
        if let cIdx = conversations.firstIndex(where: { $0.conversationId == conversationId }) {
            conversations[cIdx].lastMessageStatus = status
            saveCachedConversations()
        }
    }

    private func enqueueOfflineOutbox(_ msg: ChatMessageItem, peerUserId: String) {
        #if canImport(LibSignalClient)
        // When linked in Xcode, check connectivity first: keep .pending offline,
        // and switch to .failed on non-retryable HTTP errors (400/403/404/422/500).
        // Server logs record request_id and status code without plaintext message content.
        Task { [weak self] in
            guard let self, let client = self.authClient else { return }
            guard let prekeyUrl = URL(string: "\(client.baseURLString)/v1/devices/\(peerUserId)/prekeys"),
                  let req = client.authorizedRequest(url: prekeyUrl, method: "GET") else {
                self.markMessageStatus(conversationId: msg.conversationId, messageId: msg.messageId, status: .failed)
                return
            }
            do {
                let (_, res) = try await URLSession.shared.data(for: req)
                if let http = res as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
                    let isTransient = [429, 502, 503, 504].contains(http.statusCode)
                    self.markMessageStatus(
                        conversationId: msg.conversationId,
                        messageId: msg.messageId,
                        status: isTransient ? .pending : .failed
                    )
                }
            } catch {
                // Network offline/unreachable — keep queued as .pending for retry.
                self.markMessageStatus(conversationId: msg.conversationId, messageId: msg.messageId, status: .pending)
            }
        }
        #endif
    }
}
