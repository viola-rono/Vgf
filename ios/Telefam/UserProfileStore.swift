import Foundation
import CryptoKit
import Security

enum SocialListKind: String, CaseIterable, Identifiable {
    case followers
    case following
    case subscribers
    var id: String { rawValue }

    var label: String {
        switch self {
        case .followers: return "Followers"
        case .following: return "Following"
        case .subscribers: return "Subscribers"
        }
    }
}

enum ReportReasonOption: String, CaseIterable, Identifiable {
    case impersonation = "IMPERSONATION"
    case harassment = "HARASSMENT"
    case spam = "SPAM"
    case inappropriateContent = "INAPPROPRIATE_CONTENT"
    case scam = "SCAM"
    case other = "OTHER"
    var id: String { rawValue }

    var label: String {
        switch self {
        case .impersonation: return "Impersonation"
        case .harassment: return "Harassment"
        case .spam: return "Spam"
        case .inappropriateContent: return "Inappropriate Content"
        case .scam: return "Scam"
        case .other: return "Other"
        }
    }
}

struct PublicProfileDTO: Codable, Equatable {
    let userId: String
    var displayName: String
    var username: String
    var bio: String
    var avatarUrl: String?
    var avatarExpiresAtEpochSec: Int64?
    var isVerified: Bool
    var followersCount: Int64
    var followingCount: Int64
    var subscribersCount: Int64
    var relationship: String
    var nickname: String?
    var isBlockedByViewer: Bool
    var isBlockedByTarget: Bool
    var backgroundPhotos: [ProfileBackgroundDTO]
    var updatedAtEpochMs: Int64?

    var effectiveDisplayName: String {
        if let nick = nickname?.trimmingCharacters(in: .whitespacesAndNewlines), !nick.isEmpty {
            return nick
        }
        return displayName
    }

    var relationshipStatus: RelationshipStatus {
        RelationshipStatus(rawValue: relationship) ?? .none
    }

    var initialLetter: String {
        let source = effectiveDisplayName.trimmingCharacters(in: .whitespacesAndNewlines)
        let fallback = username.trimmingCharacters(in: .whitespacesAndNewlines)
        return String(source.first ?? fallback.first ?? "?").uppercased()
    }

    var profileLink: String? {
        let clean = UserProfileSafetyValidator.sanitizeUsername(username)
        return UserProfileSafetyValidator.isValidUsername(clean) ? "https://telefam.app/@\(clean)" : nil
    }
}

struct NicknameUpdateResponseDTO: Codable {
    let targetUserId: String
    let nickname: String?
}

struct BlockMutationResponseDTO: Codable {
    let targetUserId: String
    let blocked: Bool
    let followersCount: Int64
    let followingCount: Int64
}

struct ReportUserRequestDTO: Codable {
    let reason: String
    let impersonatedUsername: String?
    let details: String
}

struct ReportUserResponseDTO: Codable {
    let reportId: String
    let status: String
    let deduplicated: Bool
}

struct UsernameLookupResponseDTO: Codable {
    let username: String
    let exists: Bool
}

struct UserProfileRoute: Identifiable, Equatable {
    let id = UUID()
    let userId: String?
    let username: String?
    let seedDisplayName: String
}

struct PendingSocialSafetyAction: Codable, Equatable {
    let id: String
    let targetUserId: String
    let type: String // NICKNAME_SET | NICKNAME_CLEAR | BLOCK | UNBLOCK
    let value: String
    let createdAtEpochMs: Int64
}

enum UserProfileSafetyValidator {
    static let maxNicknameLength = 40
    static let maxReportDetailsLength = 500

    static func sanitizeNickname(_ raw: String) -> String {
        let stripped = raw.unicodeScalars.filter { scalar in
            !CharacterSet.controlCharacters.contains(scalar) &&
            scalar != "<" && scalar != ">" &&
            !(0x202A...0x202E).contains(scalar.value) &&
            !(0x2066...0x2069).contains(scalar.value)
        }
        let collapsed = String(String.UnicodeScalarView(stripped))
            .components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return String(collapsed.prefix(maxNicknameLength))
    }

    static func sanitizeUsername(_ raw: String) -> String {
        var cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleaned.hasPrefix("@") { cleaned.removeFirst() }
        return cleaned.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func isValidUsername(_ raw: String) -> Bool {
        let clean = sanitizeUsername(raw)
        return clean.range(of: "^[a-z0-9._]{3,24}$", options: .regularExpression) != nil
    }

    static func sanitizeDetails(_ raw: String) -> String {
        let normalized = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        let stripped = normalized.unicodeScalars.filter { scalar in
            scalar == "\n" || (
                !CharacterSet.controlCharacters.contains(scalar) &&
                !(0x202A...0x202E).contains(scalar.value) &&
                !(0x2066...0x2069).contains(scalar.value)
            )
        }
        return String(String(String.UnicodeScalarView(stripped)).prefix(maxReportDetailsLength))
    }

    static func formatCompactCount(_ count: Int64) -> String {
        let safe = max(0, count)
        if safe >= 1_000_000 {
            let m = Double(safe) / 1_000_000.0
            return m >= 10 ? String(format: "%.0fM", m) : String(format: "%.1fM", m).replacingOccurrences(of: ".0M", with: "M")
        }
        if safe >= 1_000 {
            let k = Double(safe) / 1_000.0
            return k >= 10 ? String(format: "%.0fK", k) : String(format: "%.1fK", k).replacingOccurrences(of: ".0K", with: "K")
        }
        return "\(safe)"
    }
}

private struct VisitedProfilesPayload: Codable {
    let ownerUserId: String
    var profiles: [PublicProfileDTO]
    var pendingActions: [PendingSocialSafetyAction]
}

/**
 * AES-GCM encrypted LRU cache (max 60 visited profiles) partitioned by hashed ownerUserId,
 * encrypted using a Keychain-resident symmetric key.
 */
final class VisitedProfileEncryptedCache {
    private let maxProfiles = 60
    private let keyAccount = "telefam.visited_profile.cache_key.v1"
    private let queue = DispatchQueue(label: "com.telefam.visitedProfileCache")

    private func loadOrCreateKey() -> SymmetricKey {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keyAccount,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var out: AnyObject?
        if SecItemCopyMatching(query as CFDictionary, &out) == errSecSuccess,
           let data = out as? Data, data.count == 32 {
            return SymmetricKey(data: data)
        }
        let fresh = SymmetricKey(size: .bits256)
        let raw = fresh.withUnsafeBytes { Data($0) }
        let addQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keyAccount,
            kSecValueData as String: raw,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        SecItemDelete(addQuery as CFDictionary)
        SecItemAdd(addQuery as CFDictionary, nil)
        return fresh
    }

    private func storageKey(ownerUserId: String) -> String {
        let digest = SHA256.hash(data: Data(ownerUserId.utf8))
        return "telefam_visited_profiles_" + digest.prefix(12).map { String(format: "%02x", $0) }.joined()
    }

    func getProfile(ownerUserId: String, targetUserId: String) -> PublicProfileDTO? {
        queue.sync {
            readPayloadLocked(ownerUserId: ownerUserId)?.profiles.first(where: { $0.userId == targetUserId })
        }
    }

    func upsertProfile(ownerUserId: String, profile: PublicProfileDTO) {
        queue.sync {
            var payload = readPayloadLocked(ownerUserId: ownerUserId)
                ?? VisitedProfilesPayload(ownerUserId: ownerUserId, profiles: [], pendingActions: [])
            var updated = profile
            updated.updatedAtEpochMs = Int64(Date().timeIntervalSince1970 * 1000)
            payload.profiles.removeAll { $0.userId == profile.userId }
            payload.profiles.insert(updated, at: 0)
            if payload.profiles.count > maxProfiles {
                payload.profiles = Array(payload.profiles.prefix(maxProfiles))
            }
            writePayloadLocked(ownerUserId: ownerUserId, payload: payload)
        }
    }

    func enqueueAction(ownerUserId: String, action: PendingSocialSafetyAction) {
        queue.sync {
            var payload = readPayloadLocked(ownerUserId: ownerUserId)
                ?? VisitedProfilesPayload(ownerUserId: ownerUserId, profiles: [], pendingActions: [])
            let isNick = action.type.hasPrefix("NICKNAME_")
            let isBlock = action.type == "BLOCK" || action.type == "UNBLOCK"
            payload.pendingActions.removeAll { existing in
                existing.targetUserId == action.targetUserId && (
                    (isNick && existing.type.hasPrefix("NICKNAME_")) ||
                    (isBlock && (existing.type == "BLOCK" || existing.type == "UNBLOCK"))
                )
            }
            payload.pendingActions.append(action)
            writePayloadLocked(ownerUserId: ownerUserId, payload: payload)
        }
    }

    func pendingActions(ownerUserId: String) -> [PendingSocialSafetyAction] {
        queue.sync {
            readPayloadLocked(ownerUserId: ownerUserId)?.pendingActions ?? []
        }
    }

    func removeAction(ownerUserId: String, id: String) {
        queue.sync {
            guard var payload = readPayloadLocked(ownerUserId: ownerUserId) else { return }
            payload.pendingActions.removeAll { $0.id == id }
            writePayloadLocked(ownerUserId: ownerUserId, payload: payload)
        }
    }

    func clearUser(ownerUserId: String) {
        queue.sync {
            UserDefaults.standard.removeObject(forKey: storageKey(ownerUserId: ownerUserId))
        }
    }

    private func readPayloadLocked(ownerUserId: String) -> VisitedProfilesPayload? {
        let key = storageKey(ownerUserId: ownerUserId)
        guard let blob = UserDefaults.standard.data(forKey: key) else { return nil }
        do {
            let box = try AES.GCM.SealedBox(combined: blob)
            let decrypted = try AES.GCM.open(box, using: loadOrCreateKey())
            let payload = try JSONDecoder().decode(VisitedProfilesPayload.self, from: decrypted)
            return payload.ownerUserId == ownerUserId ? payload : nil
        } catch {
            UserDefaults.standard.removeObject(forKey: key)
            return nil
        }
    }

    private func writePayloadLocked(ownerUserId: String, payload: VisitedProfilesPayload) {
        guard let json = try? JSONEncoder().encode(payload),
              let sealed = try? AES.GCM.seal(json, using: loadOrCreateKey()),
              let combined = sealed.combined else { return }
        UserDefaults.standard.set(combined, forKey: storageKey(ownerUserId: ownerUserId))
    }
}

enum RealtimeSSEEvent {
    case followChanged(actorUserId: String, targetUserId: String, relationship: String)
    case countsUpdated(userId: String, followersCount: Int64, followingCount: Int64, subscribersCount: Int64)
    case nicknameUpdated(targetUserId: String, nickname: String?)
    case blockChanged(blockerId: String, targetUserId: String, blocked: Bool)
    case profileUpdated(userId: String)
    case backgroundsUpdated(userId: String)
}

/**
 * Authenticated URLSession SSE stream client with exponential backoff reconnect.
 */
final class TelefamRealtimeSSEClient {
    private let baseURL: URL
    private let sessionStore: KeychainSessionStore
    private var streamTask: Task<Void, Never>?

    init(baseURL: URL, sessionStore: KeychainSessionStore) {
        self.baseURL = baseURL
        self.sessionStore = sessionStore
    }

    func start(onEvent: @escaping (RealtimeSSEEvent) -> Void) {
        stop()
        streamTask = Task.detached(priority: .utility) { [weak self] in
            var backoffSeconds: Double = 2
            while !Task.isCancelled {
                guard let self, let session = self.sessionStore.loadSession(), !session.accessToken.isEmpty else {
                    try? await Task.sleep(nanoseconds: 5_000_000_000)
                    continue
                }
                let url = self.baseURL.appendingPathComponent("v1/events/stream")
                var req = URLRequest(url: url)
                req.timeoutInterval = 0
                req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
                req.setValue("no-cache", forHTTPHeaderField: "Cache-Control")
                req.setValue("Bearer \(session.accessToken)", forHTTPHeaderField: "Authorization")
                req.setValue("ios", forHTTPHeaderField: "X-Client-Platform")

                do {
                    let (bytes, response) = try await URLSession.shared.bytes(for: req)
                    guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                        try? await Task.sleep(nanoseconds: UInt64(backoffSeconds * 1_000_000_000))
                        backoffSeconds = min(backoffSeconds * 2, 30)
                        continue
                    }
                    backoffSeconds = 2
                    var currentEvent = ""
                    var dataBuffer = ""
                    for try await line in bytes.lines {
                        if Task.isCancelled { break }
                        if line.hasPrefix("event:") {
                            currentEvent = line.dropFirst(6).trimmingCharacters(in: .whitespaces)
                        } else if line.hasPrefix("data:") {
                            if !dataBuffer.isEmpty { dataBuffer += "\n" }
                            dataBuffer += line.dropFirst(5).trimmingCharacters(in: .whitespaces)
                        } else if line.isEmpty {
                            if !currentEvent.isEmpty, !dataBuffer.isEmpty,
                               let parsed = Self.parse(event: currentEvent, data: dataBuffer) {
                                await MainActor.run { onEvent(parsed) }
                            }
                            currentEvent = ""
                            dataBuffer = ""
                        }
                    }
                } catch {
                    try? await Task.sleep(nanoseconds: UInt64(backoffSeconds * 1_000_000_000))
                    backoffSeconds = min(backoffSeconds * 2, 30)
                }
            }
        }
    }

    func stop() {
        streamTask?.cancel()
        streamTask = nil
    }

    private static func parse(event: String, data: String) -> RealtimeSSEEvent? {
        guard let raw = data.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: raw) as? [String: Any] else { return nil }
        switch event {
        case "follow_changed":
            return .followChanged(
                actorUserId: json["actorUserId"] as? String ?? "",
                targetUserId: json["targetUserId"] as? String ?? "",
                relationship: json["relationship"] as? String ?? "none"
            )
        case "counts_updated":
            return .countsUpdated(
                userId: json["userId"] as? String ?? "",
                followersCount: (json["followersCount"] as? NSNumber)?.int64Value ?? 0,
                followingCount: (json["followingCount"] as? NSNumber)?.int64Value ?? 0,
                subscribersCount: (json["subscribersCount"] as? NSNumber)?.int64Value ?? 0
            )
        case "nickname_updated":
            let nick = (json["nickname"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
            return .nicknameUpdated(
                targetUserId: json["targetUserId"] as? String ?? "",
                nickname: (nick?.isEmpty == false) ? nick : nil
            )
        case "block_changed":
            return .blockChanged(
                blockerId: json["blockerId"] as? String ?? "",
                targetUserId: json["targetUserId"] as? String ?? "",
                blocked: json["blocked"] as? Bool ?? false
            )
        case "profile_updated":
            return .profileUpdated(userId: json["userId"] as? String ?? "")
        case "backgrounds_updated":
            return .backgroundsUpdated(userId: json["userId"] as? String ?? "")
        default:
            return nil
        }
    }
}
