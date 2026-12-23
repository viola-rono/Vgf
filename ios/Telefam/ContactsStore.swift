import Foundation
import CryptoKit
import Security

enum ContactsTabOption: String, CaseIterable, Identifiable {
    case all, followers, following, groups, channels
    var id: String { rawValue }

    var label: String {
        switch self {
        case .all: return "All"
        case .followers: return "Followers"
        case .following: return "Following"
        case .groups: return "Groups"
        case .channels: return "Channels"
        }
    }

    var systemIcon: String {
        switch self {
        case .all: return "person.2"
        case .followers: return "star"
        case .following: return "person.badge.plus"
        case .groups: return "person.3"
        case .channels: return "paperplane"
        }
    }

    var isComingSoon: Bool {
        self == .groups || self == .channels
    }
}

enum ContactsSortOption: String, CaseIterable, Identifiable {
    case `default`, nearby, recent, name
    var id: String { rawValue }

    var label: String {
        switch self {
        case .default: return "Default"
        case .nearby: return "Nearby"
        case .recent: return "Recent"
        case .name: return "Name"
        }
    }
}

enum RelationshipStatus: String, Codable {
    case none, following, followBack = "follow_back", friends

    var nextAction: String {
        switch self {
        case .none, .followBack: return "follow"
        case .following, .friends: return "unfollow"
        }
    }

    func applyingOptimistic(action: String) -> RelationshipStatus {
        if action == "follow" {
            return (self == .followBack || self == .friends) ? .friends : .following
        } else {
            return self == .friends ? .followBack : (self == .following ? .none : self)
        }
    }
}

struct ContactItemDTO: Codable, Identifiable, Equatable {
    let userId: String
    let displayName: String
    let username: String
    let avatarUrl: String?
    let avatarExpiresAtEpochSec: Int64?
    var relationship: String
    let isNearby: Bool?
    var nickname: String? = nil

    var id: String { userId }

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
        let char = source.first ?? fallback.first ?? "?"
        return String(char).uppercased()
    }

    func usableSignedAvatarURL(nowEpochSec: Int64 = Int64(Date().timeIntervalSince1970)) -> URL? {
        guard let raw = avatarUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if let exp = avatarExpiresAtEpochSec, exp <= nowEpochSec + 5 {
            return nil
        }
        guard OwnerProfileSecurity.isSafeSignedHTTPS(raw),
              let url = URL(string: raw) else {
            return nil
        }
        return url
    }
}

struct ContactsListResponseDTO: Codable {
    let items: [ContactItemDTO]
    let nextOffset: Int?
    let hasMore: Bool
}

struct FollowMutationResponseDTO: Codable {
    let targetUserId: String
    let relationship: String
}

struct PendingFollowItem: Codable, Equatable {
    let idempotencyKey: String
    let targetUserId: String
    let action: String
    let createdAtEpochMs: Int64
}

struct DeviceDiscoverySignalsPayload: Codable {
    let countryIso: String?
    let timezoneId: String?
    let languageTag: String?

    static func collectFromDevice() -> DeviceDiscoverySignalsPayload {
        let country = Locale.current.region?.identifier.uppercased()
        let validCountry = (country?.count == 2) ? country : nil
        let tz = TimeZone.current.identifier
        let validTz = (tz.count >= 2 && tz.count <= 64) ? tz : nil
        let langCode = Locale.current.language.languageCode?.identifier.lowercased()
        let langTag: String?
        if let langCode, !langCode.isEmpty {
            langTag = validCountry != nil ? "\(langCode)-\(validCountry!)" : langCode
        } else {
            langTag = nil
        }
        return DeviceDiscoverySignalsPayload(
            countryIso: validCountry,
            timezoneId: validTz,
            languageTag: langTag
        )
    }
}

private struct ContactsCacheEnvelope: Codable {
    let ownerUserId: String
    var items: [ContactItemDTO]
    var pendingMutations: [PendingFollowItem]
}

/// Encrypted offline-first local cache for Contacts and queued follow mutations on iOS.
/// Uses an AES-GCM symmetric key stored in the Keychain (kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly).
final class ContactsEncryptedCache {
    private let fileManager = FileManager.default
    private let keyTag = "com.telefam.forrum.contacts.cachekey.v1"

    private func cacheFileURL(ownerUserId: String) -> URL? {
        guard !ownerUserId.isEmpty,
              let base = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        let dir = base.appendingPathComponent("TelefamSecureCache", isDirectory: true)
        try? fileManager.createDirectory(at: dir, withIntermediateDirectories: true)
        let hash = SHA256.hash(data: Data(ownerUserId.utf8))
            .prefix(16)
            .map { String(format: "%02x", $0) }
            .joined()
        return dir.appendingPathComponent("contacts_\(hash).enc")
    }

    private func loadOrCreateSymmetricKey() -> SymmetricKey {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keyTag,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        if SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
           let data = result as? Data,
           data.count == 32 {
            return SymmetricKey(data: data)
        }
        let newKey = SymmetricKey(size: .bits256)
        let keyData = newKey.withUnsafeBytes { Data($0) }
        let addQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keyTag,
            kSecValueData as String: keyData,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        SecItemDelete(query as CFDictionary)
        SecItemAdd(addQuery as CFDictionary, nil)
        return newKey
    }

    private func readEnvelope(ownerUserId: String) -> ContactsCacheEnvelope? {
        guard let url = cacheFileURL(ownerUserId: ownerUserId),
              let sealedData = try? Data(contentsOf: url),
              let box = try? AES.GCM.SealedBox(combined: sealedData),
              let plaintext = try? AES.GCM.open(box, using: loadOrCreateSymmetricKey()),
              let decoded = try? JSONDecoder().decode(ContactsCacheEnvelope.self, from: plaintext),
              decoded.ownerUserId == ownerUserId else {
            return nil
        }
        return decoded
    }

    private func writeEnvelope(_ envelope: ContactsCacheEnvelope) {
        guard let url = cacheFileURL(ownerUserId: envelope.ownerUserId),
              let encoded = try? JSONEncoder().encode(envelope),
              let sealed = try? AES.GCM.seal(encoded, using: loadOrCreateSymmetricKey()),
              let combined = sealed.combined else {
            return
        }
        try? combined.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    func loadUsers(ownerUserId: String, tab: ContactsTabOption, sort: ContactsSortOption, query: String) -> [ContactItemDTO] {
        let items = readEnvelope(ownerUserId: ownerUserId)?.items ?? []
        return Self.filterAndSort(items: items, tab: tab, sort: sort, query: query)
    }

    func saveUsers(ownerUserId: String, items: [ContactItemDTO]) {
        let pending = readEnvelope(ownerUserId: ownerUserId)?.pendingMutations ?? []
        writeEnvelope(ContactsCacheEnvelope(ownerUserId: ownerUserId, items: Array(items.prefix(200)), pendingMutations: pending))
    }

    func enqueueMutation(ownerUserId: String, mutation: PendingFollowItem, optimisticStatus: RelationshipStatus) {
        var envelope = readEnvelope(ownerUserId: ownerUserId) ?? ContactsCacheEnvelope(ownerUserId: ownerUserId, items: [], pendingMutations: [])
        envelope.pendingMutations.removeAll { $0.targetUserId == mutation.targetUserId }
        envelope.pendingMutations.append(mutation)
        if envelope.pendingMutations.count > 100 {
            envelope.pendingMutations = Array(envelope.pendingMutations.suffix(100))
        }
        envelope.items = envelope.items.map { user in
            if user.userId == mutation.targetUserId {
                var updated = user
                updated.relationship = optimisticStatus.rawValue
                return updated
            }
            return user
        }
        writeEnvelope(envelope)
    }

    func removeMutation(ownerUserId: String, idempotencyKey: String, serverStatus: RelationshipStatus? = nil, targetUserId: String? = nil) {
        guard var envelope = readEnvelope(ownerUserId: ownerUserId) else { return }
        envelope.pendingMutations.removeAll { $0.idempotencyKey == idempotencyKey }
        if let serverStatus, let targetUserId {
            envelope.items = envelope.items.map { user in
                if user.userId == targetUserId {
                    var updated = user
                    updated.relationship = serverStatus.rawValue
                    return updated
                }
                return user
            }
        }
        writeEnvelope(envelope)
    }

    func pendingMutations(ownerUserId: String) -> [PendingFollowItem] {
        readEnvelope(ownerUserId: ownerUserId)?.pendingMutations ?? []
    }

    func clearForUser(ownerUserId: String) {
        guard let url = cacheFileURL(ownerUserId: ownerUserId) else { return }
        try? fileManager.removeItem(at: url)
    }

    static func filterAndSort(items: [ContactItemDTO], tab: ContactsTabOption, sort: ContactsSortOption, query: String) -> [ContactItemDTO] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "", options: .anchored)
            .lowercased()
        let byTab = items.filter { item in
            switch tab {
            case .all: return true
            case .followers: return item.relationshipStatus == .followBack || item.relationshipStatus == .friends
            case .following: return item.relationshipStatus == .following || item.relationshipStatus == .friends
            case .groups, .channels: return false
            }
        }
        let byQuery = q.isEmpty ? byTab : byTab.filter {
            $0.displayName.lowercased().contains(q) || $0.username.lowercased().contains(q)
        }
        switch sort {
        case .default, .recent:
            return byQuery
        case .nearby:
            return byQuery.sorted { a, b in
                let an = a.isNearby ?? false
                let bn = b.isNearby ?? false
                if an != bn { return an && !bn }
                return a.displayName.localizedCaseInsensitiveCompare(b.displayName) == .orderedAscending
            }
        case .name:
            return byQuery.sorted {
                $0.displayName.localizedCaseInsensitiveCompare($1.displayName) == .orderedAscending
            }
        }
    }
}
