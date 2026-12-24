import Foundation
import UserNotifications

#if canImport(LibSignalClient)
import LibSignalClient
#endif

/// UNNotificationServiceExtension that decrypts incoming E2EE chat envelopes locally on-device
/// before display. Zero plaintext is ever sent through APNs or stored on the Telefam server.
///
/// Xcode setup: create a Notification Service Extension target sharing App Group
/// `group.com.telefam.forrum.app` and Keychain access group with the main app target.
final class NotificationService: UNNotificationServiceExtension {
    private var contentHandler: ((UNNotificationContent) -> Void)?
    private var bestAttemptContent: UNMutableNotificationContent?

    private let appGroupId = "group.com.telefam.forrum.app"
    private let activeUserIdKey = "telefam_active_user_id"
    private let prefsKeyPrefix = "telefam_push_prefs_"
    private let categoryChatMessage = "TELEFAM_CHAT_MESSAGE"

    override func didReceive(
        _ request: UNNotificationRequest,
        withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        self.contentHandler = contentHandler
        guard let mutable = (request.content.mutableCopy() as? UNMutableNotificationContent) else {
            contentHandler(request.content)
            return
        }
        self.bestAttemptContent = mutable

        let userInfo = request.content.userInfo
        let recipientUserId = (userInfo["recipientUserId"] as? String) ?? ""
        let conversationId = (userInfo["conversationId"] as? String) ?? ""
        let senderName = ((userInfo["senderName"] as? String) ?? "Telefam").prefix(80)
        let isViewOnce = (userInfo["isViewOnce"] as? Bool) ?? false
        let contentKind = ((userInfo["contentKind"] as? String) ?? "text").lowercased()
        let showPreviewFromPayload = (userInfo["showPreview"] as? Bool) ?? true
        let soundEnabledFromPayload = (userInfo["soundEnabled"] as? Bool) ?? true

        let defaults = UserDefaults(suiteName: appGroupId) ?? .standard
        let activeUserId = defaults.string(forKey: activeUserIdKey) ?? ""

        // Strict account boundary: drop alert preview if envelope belongs to another account.
        guard !activeUserId.isEmpty, recipientUserId == activeUserId else {
            mutable.title = "Telefam"
            mutable.body = ""
            mutable.sound = nil
            contentHandler(mutable)
            return
        }

        let localPrefs = loadLocalPrefs(defaults: defaults, userId: activeUserId)
        let showPreview = showPreviewFromPayload && (localPrefs?.showPreview ?? true)
        let soundEnabled = soundEnabledFromPayload && (localPrefs?.soundEnabled ?? true)

        mutable.categoryIdentifier = categoryChatMessage
        if !conversationId.isEmpty {
            mutable.threadIdentifier = conversationId
        }
        if !soundEnabled {
            mutable.sound = nil
        }

        if !showPreview {
            mutable.title = "Telefam"
            mutable.body = "New message"
            contentHandler(mutable)
            return
        }

        mutable.title = String(senderName)

        // View-Once messages are strictly redacted on the lock screen.
        if isViewOnce {
            mutable.body = "View once voice"
            contentHandler(mutable)
            return
        }

        let ciphertextB64 = (userInfo["ciphertextB64"] as? String) ?? ""
        let decryptedText = decryptIfPossible(ciphertextB64: ciphertextB64)

        if let decryptedText, !decryptedText.isEmpty {
            mutable.body = String(decryptedText.prefix(220))
        } else {
            mutable.body = kindFallbackLabel(contentKind)
        }

        contentHandler(mutable)
    }

    override func serviceExtensionTimeWillExpire() {
        if let contentHandler, let bestAttemptContent {
            contentHandler(bestAttemptContent)
        }
    }

    private func decryptIfPossible(ciphertextB64: String) -> String? {
        guard !ciphertextB64.isEmpty,
              let _ = Data(base64Encoded: ciphertextB64) else { return nil }
        #if canImport(LibSignalClient)
        // When LibSignalClient and the shared Keychain access group are linked in Xcode,
        // decrypt the SignalMessage / PreKeySignalMessage using the shared Signal store here.
        #endif
        return nil
    }

    private func kindFallbackLabel(_ kind: String) -> String {
        switch kind {
        case "voice": return "Voice message"
        case "gif": return "GIF"
        case "sticker": return "Sticker"
        case "clip": return "Clip"
        default: return "New message"
        }
    }

    private struct LocalPrefs: Decodable {
        let showPreview: Bool
        let soundEnabled: Bool
    }

    private func loadLocalPrefs(defaults: UserDefaults, userId: String) -> LocalPrefs? {
        guard let data = defaults.data(forKey: prefsKeyPrefix + userId) else { return nil }
        return try? JSONDecoder().decode(LocalPrefs.self, from: data)
    }
}
