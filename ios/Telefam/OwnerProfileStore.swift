import Foundation
import CryptoKit
import Security
import UIKit

enum OwnerContentTab: String, CaseIterable, Identifiable {
    case posts, reposts, locked, saved
    var id: String { rawValue }

    var label: String {
        switch self {
        case .posts: return "Posts"
        case .reposts: return "Reposts"
        case .locked: return "Locked"
        case .saved: return "Saved"
        }
    }

    var systemIcon: String {
        switch self {
        case .posts: return "square.grid.2x2"
        case .reposts: return "arrow.2.squarepath"
        case .locked: return "lock"
        case .saved: return "bookmark"
        }
    }
}

struct ProfileBackgroundDTO: Codable, Identifiable, Equatable {
    let id: String
    let url: String?
    let expiresAtEpochSec: Int64
    let sortOrder: Int
    var localKey: String? = nil
    var isPendingUpload: Bool = false

    enum CodingKeys: String, CodingKey {
        case id, url, expiresAtEpochSec, sortOrder, localKey, isPendingUpload
    }

    init(
        id: String,
        url: String?,
        expiresAtEpochSec: Int64,
        sortOrder: Int,
        localKey: String? = nil,
        isPendingUpload: Bool = false
    ) {
        self.id = id
        self.url = url
        self.expiresAtEpochSec = expiresAtEpochSec
        self.sortOrder = sortOrder
        self.localKey = localKey
        self.isPendingUpload = isPendingUpload
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        url = try c.decodeIfPresent(String.self, forKey: .url)
        expiresAtEpochSec = try c.decodeIfPresent(Int64.self, forKey: .expiresAtEpochSec) ?? 0
        sortOrder = try c.decodeIfPresent(Int.self, forKey: .sortOrder) ?? 0
        localKey = try c.decodeIfPresent(String.self, forKey: .localKey)
        isPendingUpload = try c.decodeIfPresent(Bool.self, forKey: .isPendingUpload) ?? false
    }
}

struct BackgroundListResponseDTO: Decodable {
    let items: [ProfileBackgroundDTO]
}

struct CachedOwnerProfilePayload: Codable {
    let ownerUserId: String
    let displayName: String
    let username: String
    let dateOfBirth: String
    let gender: String
    let bio: String
    let avatarUrl: String?
    let profileCompleted: Bool
    let isVerified: Bool
    let followersCount: Int64
    let followingCount: Int64
    var backgrounds: [ProfileBackgroundDTO]
    let updatedAtEpochMs: Int64
}

struct PendingOwnerProfileMutation: Codable, Identifiable {
    let id: String
    let type: String // "UPLOAD_AVATAR", "ADD_BACKGROUND", "DELETE_BACKGROUND", "REORDER_BACKGROUNDS"
    let targetId: String?
    let localBlobKey: String?
    let orderedIds: [String]
    let createdAtEpochMs: Int64
}

private struct OwnerProfileEnvelope: Codable {
    let ownerUserId: String
    var profile: CachedOwnerProfilePayload?
    var pendingMutations: [PendingOwnerProfileMutation]
}

enum OwnerProfileSecurity {
    static func isSafeSignedHTTPS(_ raw: String?) -> Bool {
        guard let raw, let url = URL(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              let scheme = url.scheme?.lowercased(), scheme == "https",
              let rawHost = url.host?.lowercased(), !rawHost.isEmpty else {
            return false
        }
        let host = rawHost
            .trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
        if host == "localhost" || host.hasSuffix(".local") ||
            host == "0.0.0.0" || host == "::1" || host == "::" ||
            host.hasPrefix("127.") || host.hasPrefix("10.") ||
            host.hasPrefix("169.254.") || host.hasPrefix("192.168.") ||
            host.hasPrefix("fc") || host.hasPrefix("fd") || host.hasPrefix("fe80:") {
            return false
        }
        if host.hasPrefix("172.") {
            let parts = host.split(separator: ".")
            if parts.count >= 2, let second = Int(parts[1]), (16...31).contains(second) {
                return false
            }
        }
        return true
    }

    static func shareProfileURL(username: String) -> URL? {
        let clean = username.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "", options: .anchored)
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "._"))
        guard clean.count >= 3 && clean.count <= 30,
              clean.unicodeScalars.allSatisfy({ allowed.contains($0) }) else {
            return nil
        }
        return URL(string: "https://telefam.app/@\(clean)")
    }

    static func formatCompactCount(_ count: Int64) -> String {
        let safe = max(0, count)
        if safe >= 1_000_000_000 { return formatDecimal(Double(safe) / 1_000_000_000.0, "B") }
        if safe >= 1_000_000 { return formatDecimal(Double(safe) / 1_000_000.0, "M") }
        if safe >= 1_000 { return formatDecimal(Double(safe) / 1_000.0, "K") }
        return "\(safe)"
    }

    private static func formatDecimal(_ value: Double, _ suffix: String) -> String {
        let text = String(format: "%.1f", value)
        if text.hasSuffix(".0") {
            return "\(text.dropLast(2))\(suffix)"
        }
        return "\(text)\(suffix)"
    }
}

/**
 * Keychain AES-GCM encrypted local store for the owner's profile snapshot, sanitized JPEG blobs,
 * and pending offline mutations. Strictly partitioned by SHA-256 hashed userId and wiped on logout.
 */
final class OwnerProfileEncryptedStore {
    static let maxBackgrounds = 5
    static let avatarBlobKey = "owner_avatar"
    static let mutationUploadAvatar = "UPLOAD_AVATAR"
    static let mutationAddBackground = "ADD_BACKGROUND"
    static let mutationDeleteBackground = "DELETE_BACKGROUND"
    static let mutationReorderBackgrounds = "REORDER_BACKGROUNDS"

    private let keychainAccount = "com.telefam.forrum.ownerprofile.key"
    private let defaults = UserDefaults.standard
    private let fileManager = FileManager.default

    private var baseBlobDirectory: URL {
        let caches = fileManager.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        let dir = caches.appendingPathComponent("telefam_owner_profile_blobs", isDirectory: true)
        try? fileManager.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    static func bgBlobKey(for id: String) -> String {
        let clean = id.filter { $0.isLetter || $0.isNumber || $0 == "_" || $0 == "-" }
        return "bg_\(String(clean.prefix(48)))"
    }

    func readProfile(ownerUserId: String) -> CachedOwnerProfilePayload? {
        return readEnvelope(ownerUserId: ownerUserId)?.profile
    }

    func saveProfile(ownerUserId: String, profile: CachedOwnerProfilePayload) {
        guard !ownerUserId.isEmpty else { return }
        var env = readEnvelope(ownerUserId: ownerUserId)
            ?? OwnerProfileEnvelope(ownerUserId: ownerUserId, profile: nil, pendingMutations: [])
        var clamped = profile
        clamped.backgrounds = Array(profile.backgrounds.prefix(Self.maxBackgrounds))
        env.profile = clamped
        writeEnvelope(ownerUserId: ownerUserId, envelope: env)
    }

    func pendingMutations(ownerUserId: String) -> [PendingOwnerProfileMutation] {
        return readEnvelope(ownerUserId: ownerUserId)?.pendingMutations ?? []
    }

    func enqueueMutation(ownerUserId: String, mutation: PendingOwnerProfileMutation) {
        guard !ownerUserId.isEmpty else { return }
        var env = readEnvelope(ownerUserId: ownerUserId)
            ?? OwnerProfileEnvelope(ownerUserId: ownerUserId, profile: nil, pendingMutations: [])
        if mutation.type == Self.mutationUploadAvatar {
            env.pendingMutations.removeAll { $0.type == Self.mutationUploadAvatar }
        } else if mutation.type == Self.mutationReorderBackgrounds {
            env.pendingMutations.removeAll { $0.type == Self.mutationReorderBackgrounds }
        }
        env.pendingMutations.append(mutation)
        if env.pendingMutations.count > 20 {
            env.pendingMutations = Array(env.pendingMutations.suffix(20))
        }
        writeEnvelope(ownerUserId: ownerUserId, envelope: env)
    }

    func removeMutation(ownerUserId: String, mutationId: String, deleteBlob: Bool = true) {
        guard var env = readEnvelope(ownerUserId: ownerUserId) else { return }
        if deleteBlob, let key = env.pendingMutations.first(where: { $0.id == mutationId })?.localBlobKey {
            deleteBlobFile(ownerUserId: ownerUserId, blobKey: key)
        }
        env.pendingMutations.removeAll { $0.id == mutationId }
        writeEnvelope(ownerUserId: ownerUserId, envelope: env)
    }

    func saveEncryptedBlob(ownerUserId: String, blobKey: String, data: Data) {
        guard !ownerUserId.isEmpty, isSafeBlobKey(blobKey), !data.isEmpty,
              let symmetricKey = loadOrCreateKey(),
              let sealed = try? AES.GCM.seal(data, using: symmetricKey).combined else {
            return
        }
        let userDir = userDirectory(for: ownerUserId)
        try? fileManager.createDirectory(at: userDir, withIntermediateDirectories: true)
        let target = userDir.appendingPathComponent("\(blobKey).enc")
        try? sealed.write(to: target, options: .completeFileProtectionUntilFirstUserAuthentication)
    }

    func readEncryptedBlob(ownerUserId: String, blobKey: String) -> Data? {
        guard !ownerUserId.isEmpty, isSafeBlobKey(blobKey),
              let symmetricKey = loadOrCreateKey() else {
            return nil
        }
        let target = userDirectory(for: ownerUserId).appendingPathComponent("\(blobKey).enc")
        guard let sealedData = try? Data(contentsOf: target),
              let box = try? AES.GCM.SealedBox(combined: sealedData),
              let plain = try? AES.GCM.open(box, using: symmetricKey) else {
            return nil
        }
        return plain
    }

    func deleteBlobFile(ownerUserId: String, blobKey: String) {
        guard !ownerUserId.isEmpty, isSafeBlobKey(blobKey) else { return }
        let target = userDirectory(for: ownerUserId).appendingPathComponent("\(blobKey).enc")
        try? fileManager.removeItem(at: target)
    }

    func clearUser(ownerUserId: String) {
        guard !ownerUserId.isEmpty else { return }
        defaults.removeObject(forKey: defaultsKey(ownerUserId))
        try? fileManager.removeItem(at: userDirectory(for: ownerUserId))
    }

    private func readEnvelope(ownerUserId: String) -> OwnerProfileEnvelope? {
        guard !ownerUserId.isEmpty,
              let blob = defaults.data(forKey: defaultsKey(ownerUserId)),
              let key = loadOrCreateKey(),
              let box = try? AES.GCM.SealedBox(combined: blob),
              let json = try? AES.GCM.open(box, using: key),
              let env = try? JSONDecoder().decode(OwnerProfileEnvelope.self, from: json),
              env.ownerUserId == ownerUserId else {
            return nil
        }
        return env
    }

    private func writeEnvelope(ownerUserId: String, envelope: OwnerProfileEnvelope) {
        guard let key = loadOrCreateKey(),
              let json = try? JSONEncoder().encode(envelope),
              let sealed = try? AES.GCM.seal(json, using: key).combined else {
            return
        }
        defaults.set(sealed, forKey: defaultsKey(ownerUserId))
    }

    private func userDirectory(for ownerUserId: String) -> URL {
        return baseBlobDirectory.appendingPathComponent(hashedUserId(ownerUserId), isDirectory: true)
    }

    private func defaultsKey(_ ownerUserId: String) -> String {
        return "telefam_owner_profile_\(hashedUserId(ownerUserId))"
    }

    private func hashedUserId(_ ownerUserId: String) -> String {
        let digest = SHA256.hash(data: Data(ownerUserId.utf8))
        return digest.prefix(16).map { String(format: "%02x", $0) }.joined()
    }

    private func isSafeBlobKey(_ key: String) -> Bool {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "_-"))
        return key.count >= 4 && key.count <= 64 && key.unicodeScalars.allSatisfy { allowed.contains($0) }
    }

    private func loadOrCreateKey() -> SymmetricKey? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keychainAccount,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        if SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
           let data = result as? Data, data.count == 32 {
            return SymmetricKey(data: data)
        }
        let newKey = SymmetricKey(size: .bits256)
        let keyData = newKey.withUnsafeBytes { Data($0) }
        let addQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: keychainAccount,
            kSecValueData as String: keyData,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        SecItemDelete(query as CFDictionary)
        guard SecItemAdd(addQuery as CFDictionary, nil) == errSecSuccess else { return nil }
        return newKey
    }
}
