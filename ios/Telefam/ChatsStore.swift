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
    var whoCanForward: ChatPrivacyToggleOption = .anyone
    var onlineIndicators: ChatPrivacyToggleOption = .anyone
    var lastSeen: ChatPrivacyToggleOption = .anyone
    var whoCanMessage: WhoCanMessageOptionIOS = .anyone

    enum CodingKeys: String, CodingKey {
        case readReceipts, deliveryStatus, typingIndicators
        case whoCanScreenshot, whoCanShareChats, whoCanSaveMedia
        case whoCanCopyMessage, whoCanForward, onlineIndicators, lastSeen, whoCanMessage
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        readReceipts = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .readReceipts) ?? .anyone
        deliveryStatus = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .deliveryStatus) ?? .anyone
        typingIndicators = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .typingIndicators) ?? .anyone
        whoCanScreenshot = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .whoCanScreenshot) ?? .anyone
        whoCanShareChats = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .whoCanShareChats) ?? .anyone
        whoCanSaveMedia = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .whoCanSaveMedia) ?? .anyone
        whoCanCopyMessage = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .whoCanCopyMessage) ?? .anyone
        whoCanForward = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .whoCanForward) ?? .anyone
        onlineIndicators = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .onlineIndicators) ?? .anyone
        lastSeen = try c.decodeIfPresent(ChatPrivacyToggleOption.self, forKey: .lastSeen) ?? .anyone
        whoCanMessage = try c.decodeIfPresent(WhoCanMessageOptionIOS.self, forKey: .whoCanMessage) ?? .anyone
    }
}

struct EffectiveChatPrivacyIOS: Codable, Equatable {
    var showReadReceipts: Bool = true
    var showDeliveryStatus: Bool = true
    var showTyping: Bool = true
    var canScreenshot: Bool = true
    var canShareChats: Bool = true
    var canSaveMedia: Bool = true
    var canCopyMessage: Bool = true
    var canForward: Bool = true
    var showOnline: Bool = true
    var showLastSeen: Bool = true

    static let allAllowed = EffectiveChatPrivacyIOS()

    enum CodingKeys: String, CodingKey {
        case showReadReceipts, showDeliveryStatus, showTyping
        case canScreenshot, canShareChats, canSaveMedia
        case canCopyMessage, canForward, showOnline, showLastSeen
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        showReadReceipts = try c.decodeIfPresent(Bool.self, forKey: .showReadReceipts) ?? true
        showDeliveryStatus = try c.decodeIfPresent(Bool.self, forKey: .showDeliveryStatus) ?? true
        showTyping = try c.decodeIfPresent(Bool.self, forKey: .showTyping) ?? true
        canScreenshot = try c.decodeIfPresent(Bool.self, forKey: .canScreenshot) ?? true
        canShareChats = try c.decodeIfPresent(Bool.self, forKey: .canShareChats) ?? true
        canSaveMedia = try c.decodeIfPresent(Bool.self, forKey: .canSaveMedia) ?? true
        canCopyMessage = try c.decodeIfPresent(Bool.self, forKey: .canCopyMessage) ?? true
        canForward = try c.decodeIfPresent(Bool.self, forKey: .canForward) ?? true
        showOnline = try c.decodeIfPresent(Bool.self, forKey: .showOnline) ?? true
        showLastSeen = try c.decodeIfPresent(Bool.self, forKey: .showLastSeen) ?? true
    }
}

struct MessageReactionIOS: Codable, Equatable, Hashable {
    let userId: String
    let emoji: String
}

struct PinnedMessageIOS: Codable, Equatable, Identifiable {
    let conversationId: String
    let clientMessageId: String
    let contentKind: String
    let pinnedByUserId: String?
    let pinnedAtEpochMs: Int64
    var id: String { clientMessageId }
}

struct ForwardedFromIOS: Codable, Equatable {
    let userId: String
    let displayName: String
    let username: String
    let avatarUrl: String?
}

struct MessageContextActionsIOS: Equatable {
    let showReply: Bool
    let showCopy: Bool
    let showForward: Bool
    let showPin: Bool
    let isPinned: Bool
    let showEdit: Bool
    let showDeleteForMe: Bool
    let showDeleteForEveryone: Bool
}

enum PinActionOutcomeIOS {
    case pinned([PinnedMessageIOS])
    case limitReached([PinnedMessageIOS])
    case failed(String)
}

enum MessageActionPolicyIOS {
    static let maxPins = 3
    static let quickEmojis = ["❤️", "👍", "👎", "🔥", "🥰", "👏", "😀"]
    static let extendedEmojis = [
        "😂", "😮", "😢", "🙏", "🎉", "💯", "😍", "🤔",
        "🤝", "✨", "😎", "🥳", "🤯", "😇", "👀", "🫡",
        "💪", "🙌", "🤩", "😘", "😤", "💔", "⭐", "🚀"
    ]

    static func resolveActions(
        msg: ChatMessageItem,
        canCopyMessage: Bool,
        canForwardMessage: Bool,
        isPinned: Bool
    ) -> MessageContextActionsIOS {
        let isText = msg.msgType == .text
        let hasText = !msg.bodyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let isSynced = !msg.messageId.hasPrefix("local_")
        let isNotUnsent = msg.unsentAtEpochMs == nil
        return MessageContextActionsIOS(
            showReply: isNotUnsent,
            showCopy: isNotUnsent && !msg.isViewOnce && isText && hasText && canCopyMessage,
            showForward: isNotUnsent && !msg.isViewOnce && canForwardMessage,
            showPin: isNotUnsent && !msg.isViewOnce && isSynced,
            isPinned: isPinned,
            showEdit: isNotUnsent && msg.isFromMe && isText && !msg.isViewOnce,
            showDeleteForMe: true,
            showDeleteForEveryone: isNotUnsent && msg.isFromMe
        )
    }

    static func decrementUnreadSafely(currentUnread: Int, delta: Int, authoritativeCount: Int?) -> Int {
        if let auth = authoritativeCount, auth >= 0 { return auth }
        return max(0, currentUnread + delta)
    }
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
    var pinnedMessages: [PinnedMessageIOS] = []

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
        case peerLastDeliveredAtEpochMs, effectivePrivacy, pinnedMessages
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
        effectivePrivacy: EffectiveChatPrivacyIOS = .allAllowed,
        pinnedMessages: [PinnedMessageIOS] = []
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
        self.pinnedMessages = pinnedMessages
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
        pinnedMessages = try c.decodeIfPresent([PinnedMessageIOS].self, forKey: .pinnedMessages) ?? []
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
    var editedAtEpochMs: Int64? = nil
    var unsentAtEpochMs: Int64? = nil
    var forwardedFrom: ForwardedFromIOS? = nil
    var reactions: [MessageReactionIOS] = []

    var id: String { messageId }
    var actionClientMessageId: String {
        clientIdempotencyKey.isEmpty ? messageId : clientIdempotencyKey
    }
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
    @Published var disintegratingMessageIds: Set<String> = []
    @Published var isSyncing = false
    @Published var hasPinBackup = false
    @Published var tabBadgeHiddenUpTo = 0

    var currentOwnerUserId: String { ownerUserId }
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
              let type = (json["event"] as? String) ?? (json["type"] as? String) else {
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
               let ts = (json["readUpToEpochMs"] as? NSNumber)?.int64Value,
               let idx = conversations.firstIndex(where: { $0.conversationId == convId }) {
                conversations[idx].peerLastReadAtEpochMs = max(conversations[idx].peerLastReadAtEpochMs, ts)
                saveCachedConversations()
            }
        case "delivery_receipt":
            if let convId = json["conversationId"] as? String,
               let ts = (json["deliveredUpToEpochMs"] as? NSNumber)?.int64Value,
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
        case "message_reaction":
            if let convId = json["conversationId"] as? String,
               let msgId = json["clientMessageId"] as? String,
               let rawArr = json["reactions"] as? [[String: Any]] {
                let reactions = rawArr.compactMap { dict -> MessageReactionIOS? in
                    guard let uid = dict["userId"] as? String, let emoji = dict["emoji"] as? String else { return nil }
                    return MessageReactionIOS(userId: uid, emoji: emoji)
                }
                if var arr = messagesByConvo[convId],
                   let idx = arr.firstIndex(where: { $0.actionClientMessageId == msgId || $0.messageId == msgId }) {
                    arr[idx].reactions = reactions
                    messagesByConvo[convId] = arr
                }
            }
        case "message_edited":
            if let convId = json["conversationId"] as? String,
               let msgId = json["clientMessageId"] as? String,
               let editedAt = (json["editedAtEpochMs"] as? NSNumber)?.int64Value {
                if var arr = messagesByConvo[convId],
                   let idx = arr.firstIndex(where: { $0.actionClientMessageId == msgId || $0.messageId == msgId }) {
                    arr[idx].editedAtEpochMs = editedAt
                    messagesByConvo[convId] = arr
                }
            }
        case "message_pinned", "message_unpinned":
            if let convId = json["conversationId"] as? String {
                let pins = parsePinArray(json["activePins"] as? [[String: Any]])
                if let idx = conversations.firstIndex(where: { $0.conversationId == convId }) {
                    conversations[idx].pinnedMessages = pins
                    saveCachedConversations()
                }
            }
        case "message_deleted_for_me":
            if let convId = json["conversationId"] as? String,
               let msgId = json["clientMessageId"] as? String {
                messagesByConvo[convId]?.removeAll { $0.actionClientMessageId == msgId || $0.messageId == msgId }
            }
        case "message_unsent":
            if let convId = json["conversationId"] as? String,
               let msgId = json["clientMessageId"] as? String {
                let senderId = json["senderId"] as? String ?? ""
                let pins = parsePinArray(json["activePins"] as? [[String: Any]])
                if let idx = conversations.firstIndex(where: { $0.conversationId == convId }) {
                    conversations[idx].pinnedMessages = pins
                    // Decrement unread count in real time exclusively for the recipient.
                    if senderId != ownerUserId {
                        let authCount = (json["recipientUnreadCount"] as? NSNumber)?.intValue
                        let delta = (json["unreadCountDelta"] as? NSNumber)?.intValue ?? 0
                        conversations[idx].unreadCount = MessageActionPolicyIOS.decrementUnreadSafely(
                            currentUnread: conversations[idx].unreadCount,
                            delta: delta,
                            authoritativeCount: authCount
                        )
                    }
                    saveCachedConversations()
                }
                triggerDisintegrateAndDelete(conversationId: convId, messageId: msgId)
            }
        default:
            await refreshConversations()
        }
    }

    private func parsePinArray(_ raw: [[String: Any]]?) -> [PinnedMessageIOS] {
        guard let raw else { return [] }
        return raw.compactMap { dict in
            guard let mid = dict["clientMessageId"] as? String, !mid.isEmpty else { return nil }
            return PinnedMessageIOS(
                conversationId: dict["conversationId"] as? String ?? "",
                clientMessageId: mid,
                contentKind: dict["contentKind"] as? String ?? "text",
                pinnedByUserId: dict["pinnedByUserId"] as? String,
                pinnedAtEpochMs: (dict["pinnedAtEpochMs"] as? NSNumber)?.int64Value ?? 0
            )
        }
    }

    func triggerDisintegrateAndDelete(conversationId: String, messageId: String) {
        if !disintegratingMessageIds.contains(messageId) {
            disintegratingMessageIds.insert(messageId)
            Task { @MainActor in
                // Allow 680 ms Telegram-style particle disintegration animation before removing row.
                try? await Task.sleep(nanoseconds: 680_000_000)
                messagesByConvo[conversationId]?.removeAll {
                    $0.actionClientMessageId == messageId || $0.messageId == messageId
                }
                disintegratingMessageIds.remove(messageId)
            }
        }
    }

    func toggleReaction(conversationId: String, msg: ChatMessageItem, emoji: String) async {
        let mid = msg.actionClientMessageId
        guard var arr = messagesByConvo[conversationId],
              let idx = arr.firstIndex(where: { $0.id == msg.id }) else { return }
        let prev = arr[idx].reactions
        let already = prev.contains { $0.userId == ownerUserId && $0.emoji == emoji }
        arr[idx].reactions = already
            ? prev.filter { !($0.userId == ownerUserId && $0.emoji == emoji) }
            : prev + [MessageReactionIOS(userId: ownerUserId, emoji: emoji)]
        messagesByConvo[conversationId] = arr

        guard !mid.hasPrefix("local_"),
              let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/messages/\(mid)/reaction"),
              var req = client.authorizedRequest(url: url, method: "PUT") else { return }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        struct Body: Codable { let emoji: String }
        req.httpBody = try? JSONEncoder().encode(Body(emoji: emoji))
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                if var rollback = messagesByConvo[conversationId],
                   let rIdx = rollback.firstIndex(where: { $0.id == msg.id }) {
                    rollback[rIdx].reactions = prev
                    messagesByConvo[conversationId] = rollback
                }
                return
            }
            struct Resp: Codable { let reactions: [MessageReactionIOS] }
            if let decoded = try? JSONDecoder().decode(Resp.self, from: data),
               var updated = messagesByConvo[conversationId],
               let uIdx = updated.firstIndex(where: { $0.id == msg.id }) {
                updated[uIdx].reactions = decoded.reactions
                messagesByConvo[conversationId] = updated
            }
        } catch {
            if var rollback = messagesByConvo[conversationId],
               let rIdx = rollback.firstIndex(where: { $0.id == msg.id }) {
                rollback[rIdx].reactions = prev
                messagesByConvo[conversationId] = rollback
            }
        }
    }

    func editMessage(conversationId: String, msg: ChatMessageItem, newText: String) async -> Bool {
        let trimmed = newText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, msg.isFromMe,
              var arr = messagesByConvo[conversationId],
              let idx = arr.firstIndex(where: { $0.id == msg.id }) else { return false }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        arr[idx].bodyText = trimmed
        arr[idx].editedAtEpochMs = nowMs
        messagesByConvo[conversationId] = arr
        return true
    }

    func pinMessage(conversationId: String, msg: ChatMessageItem) async -> PinActionOutcomeIOS {
        let mid = msg.actionClientMessageId
        guard let client = authClient,
              !mid.hasPrefix("local_"),
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/messages/\(mid)/pin"),
              let req = client.authorizedRequest(url: url, method: "POST") else {
            return .failed("Pin unavailable")
        }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse else { return .failed("Pin failed") }
            if http.statusCode == 409 {
                let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
                let pins = parsePinArray(json?["activePins"] as? [[String: Any]])
                return .limitReached(pins)
            }
            guard (200...299).contains(http.statusCode) else { return .failed("Pin failed") }
            struct Resp: Codable { let items: [PinnedMessageIOS] }
            let items = (try? JSONDecoder().decode(Resp.self, from: data))?.items ?? []
            if let idx = conversations.firstIndex(where: { $0.conversationId == conversationId }) {
                conversations[idx].pinnedMessages = items
                saveCachedConversations()
            }
            return .pinned(items)
        } catch {
            return .failed("Pin failed")
        }
    }

    func unpinMessage(conversationId: String, clientMessageId: String) async -> Bool {
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/messages/\(clientMessageId)/pin"),
              let req = client.authorizedRequest(url: url, method: "DELETE") else { return false }
        do {
            let (data, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode) else { return false }
            struct Resp: Codable { let items: [PinnedMessageIOS] }
            let items = (try? JSONDecoder().decode(Resp.self, from: data))?.items ?? []
            if let idx = conversations.firstIndex(where: { $0.conversationId == conversationId }) {
                conversations[idx].pinnedMessages = items
                saveCachedConversations()
            }
            return true
        } catch {
            return false
        }
    }

    func deleteForMe(conversationId: String, msg: ChatMessageItem) async {
        let mid = msg.actionClientMessageId
        messagesByConvo[conversationId]?.removeAll { $0.id == msg.id }
        guard !mid.hasPrefix("local_"),
              let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/messages/\(mid)/me"),
              let req = client.authorizedRequest(url: url, method: "DELETE") else { return }
        _ = try? await URLSession.shared.data(for: req)
    }

    func unsendForEveryone(conversationId: String, msg: ChatMessageItem) async -> Bool {
        let mid = msg.actionClientMessageId
        if mid.hasPrefix("local_") {
            triggerDisintegrateAndDelete(conversationId: conversationId, messageId: mid)
            return true
        }
        guard let client = authClient,
              let url = URL(string: "\(client.baseURLString)/v1/chats/\(conversationId)/messages/\(mid)"),
              let req = client.authorizedRequest(url: url, method: "DELETE") else { return false }
        do {
            let (_, res) = try await URLSession.shared.data(for: req)
            guard let http = res as? HTTPURLResponse, (200...299).contains(http.statusCode) else { return false }
            triggerDisintegrateAndDelete(conversationId: conversationId, messageId: mid)
            return true
        } catch {
            return false
        }
    }

    func forwardMessage(_ source: ChatMessageItem, from conv: ChatConversationItem, to targets: [ChatConversationItem]) async -> Bool {
        guard conv.effectivePrivacy.canForward, !source.isViewOnce, !targets.isEmpty else { return false }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let fwdMeta = ForwardedFromIOS(
            userId: source.forwardedFrom?.userId ?? source.senderId,
            displayName: source.forwardedFrom?.displayName ?? (source.isFromMe ? "You" : conv.effectiveDisplayName),
            username: source.forwardedFrom?.username ?? (source.isFromMe ? "" : conv.peerUsername),
            avatarUrl: source.forwardedFrom?.avatarUrl ?? (source.isFromMe ? nil : conv.visibleAvatarUrl)
        )
        for target in targets.prefix(10) {
            let idem = UUID().uuidString
            let copy = ChatMessageItem(
                messageId: "local_\(idem)",
                conversationId: target.conversationId,
                senderId: ownerUserId,
                isFromMe: true,
                serverSeq: Int64.max / 2,
                msgType: source.msgType,
                bodyText: source.bodyText,
                mediaUrl: source.mediaUrl,
                voiceDurationMs: source.voiceDurationMs,
                replySnippet: nil,
                isViewOnce: false,
                viewOnceConsumed: false,
                timestampMs: nowMs,
                status: .pending,
                clientIdempotencyKey: idem,
                forwardedFrom: fwdMeta
            )
            var arr = messagesByConvo[target.conversationId] ?? []
            arr.append(copy)
            messagesByConvo[target.conversationId] = arr
            enqueueOfflineOutbox(copy, peerUserId: target.peerUserId)
        }
        return true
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
