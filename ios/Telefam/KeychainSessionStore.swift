import Foundation
import Security

struct StoredSession: Codable, Equatable {
    let userId: String
    let accessToken: String
    let refreshToken: String
    let accessExpiresAtEpochSec: Int64
    let authProvider: String
    let maskedIdentifier: String
    let profileCompleted: Bool

    init(
        userId: String,
        accessToken: String,
        refreshToken: String,
        accessExpiresAtEpochSec: Int64,
        authProvider: String,
        maskedIdentifier: String,
        profileCompleted: Bool = false
    ) {
        self.userId = userId
        self.accessToken = accessToken
        self.refreshToken = refreshToken
        self.accessExpiresAtEpochSec = accessExpiresAtEpochSec
        self.authProvider = authProvider
        self.maskedIdentifier = maskedIdentifier
        self.profileCompleted = profileCompleted
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        userId = try c.decode(String.self, forKey: .userId)
        accessToken = try c.decode(String.self, forKey: .accessToken)
        refreshToken = try c.decode(String.self, forKey: .refreshToken)
        accessExpiresAtEpochSec = try c.decode(Int64.self, forKey: .accessExpiresAtEpochSec)
        authProvider = try c.decode(String.self, forKey: .authProvider)
        maskedIdentifier = try c.decode(String.self, forKey: .maskedIdentifier)
        profileCompleted = try c.decodeIfPresent(Bool.self, forKey: .profileCompleted) ?? false
    }
}

/// Hardware-backed iOS Keychain Services storage for encrypted tokens & opaque device ID.
final class KeychainSessionStore {
    private let service = "com.telefam.forrum.app.auth"
    private let sessionAccount = "session_v1"
    private let deviceIdAccount = "device_id_v1"

    func getOrCreateDeviceId() -> String {
        if let existing = readData(account: deviceIdAccount),
           let id = String(data: existing, encoding: .utf8),
           !id.isEmpty {
            return id
        }
        let fresh = UUID().uuidString
        saveData(Data(fresh.utf8), account: deviceIdAccount)
        return fresh
    }

    func saveSession(_ session: StoredSession) {
        guard let data = try? JSONEncoder().encode(session) else { return }
        saveData(data, account: sessionAccount)
    }

    func loadSession() -> StoredSession? {
        guard let data = readData(account: sessionAccount) else { return nil }
        return try? JSONDecoder().decode(StoredSession.self, from: data)
    }

    func updateProfileCompleted(_ completed: Bool) {
        guard let current = loadSession(), current.profileCompleted != completed else { return }
        let updated = StoredSession(
            userId: current.userId,
            accessToken: current.accessToken,
            refreshToken: current.refreshToken,
            accessExpiresAtEpochSec: current.accessExpiresAtEpochSec,
            authProvider: current.authProvider,
            maskedIdentifier: current.maskedIdentifier,
            profileCompleted: completed
        )
        saveSession(updated)
    }

    func clearSession() {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: sessionAccount
        ]
        SecItemDelete(query as CFDictionary)
    }

    @discardableResult
    func rotateDeviceId() -> String {
        let fresh = UUID().uuidString
        saveData(Data(fresh.utf8), account: deviceIdAccount)
        return fresh
    }

    private func saveData(_ data: Data, account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        SecItemDelete(query as CFDictionary)
        var attributes = query
        attributes[kSecValueData as String] = data
        attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(attributes as CFDictionary, nil)
    }

    private func readData(account: String) -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else {
            return nil
        }
        return result as? Data
    }
}
